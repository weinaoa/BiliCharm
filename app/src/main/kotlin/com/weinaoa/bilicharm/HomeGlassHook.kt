/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.*
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.*
import android.view.*
import android.widget.*
import java.lang.reflect.Field
import java.util.*
import java.util.function.Supplier
import androidx.core.net.toUri
import androidx.core.view.isVisible

/** Host adapter only. Presentation, optics, gestures and the panel are independent new components. */
@androidx.annotation.RequiresApi(33)
internal class HomeGlassHook(private val settings: Supplier<Config>) {
    private val states = WeakHashMap<Activity, State>()
    private var forwarding = false
    @Volatile private var iconFields: IconFields? = null
    private var launcher: String? = null
    private fun prepare(activity: Activity) {
        if (states.containsKey(activity)) return
        if (!HostHome.matches(activity) && (HostHome.activity != null || activity.javaClass.name != launcher)) return
        val state = State(activity); states[activity] = state
        state.decor.viewTreeObserver.addOnPreDrawListener(state.draw)
        state.decor.viewTreeObserver.addOnScrollChangedListener(state.scroll)
    }
    fun resolve(dex: HostDex) {
        runCatching { HomeComposeFeed.install(dex) }
            .onFailure { HookRuntime.log("HOME_COMPOSE_UNAVAILABLE: $it") }
        iconFields = runCatching { findIconFields(dex) }
            .onFailure { HookRuntime.log("HOME_TAB_ICONS_UNSUPPORTED: $it") }.getOrNull()
    }

    fun install(application: Application, launcher: String? = null) {
        this.launcher = launcher
        Reflector.findAndHookMethod(ViewGroup::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (!forwarding && hidden.contains(p.thisObject)) p.setResult(false)
            }
        })
        Reflector.findAndHookMethod(Activity::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) { states[p.thisObject]?.burst() }
        })
        StartupActivities.attach(application, object : Application.ActivityLifecycleCallbacks {
            // Prepare before the host's onCreate, matching HyperModifier's first-frame guard.
            // This hook runs only on API 33+, where the pre-created callback is available.
            override fun onActivityPreCreated(a: Activity, b: Bundle?) { prepare(a) }
            override fun onActivityCreated(a: Activity, b: Bundle?) { prepare(a) }
            override fun onActivityResumed(a: Activity) { states[a]?.let { it.resumed = true; it.handler.removeCallbacks(it.tick); it.update(); it.handler.post(it.tick) } }
            override fun onActivityPaused(a: Activity) { states[a]?.let { it.resumed = false; it.handler.removeCallbacks(it.tick); it.overlay?.interactive(false) } }
            override fun onActivityDestroyed(a: Activity) { states.remove(a)?.let { s ->
                s.resumed = false; s.handler.removeCallbacksAndMessages(null); s.header.clear(); s.restore()
                if (s.decor.viewTreeObserver.isAlive) { s.decor.viewTreeObserver.removeOnPreDrawListener(s.draw); s.decor.viewTreeObserver.removeOnScrollChangedListener(s.scroll) }
            } }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        })
        HookRuntime.log("[BiliCharm] SOFT_GLASS_HOME_READY")
    }

    private class IconFields(val glyph: Field, val normal: Field?, val active: Field?) {
        fun urls(model: Any): BilibiliDefaultIconUrls? {
            val normalUrl = normal?.get(model) as? String
            val activeUrl = active?.get(model) as? String
            return if (!normalUrl.isNullOrBlank() && !activeUrl.isNullOrBlank()) {
                BilibiliDefaultIconUrls(normalUrl, activeUrl)
            } else null
        }
    }

    private fun findIconFields(dex: HostDex): IconFields {
        val tabHost = "com.bilibili.lib.homepage.widget.TabHost"
        val paint = dex.method("native home tab image renderer") {
            matcher {
                declaredClass(tabHost)
                paramTypes(listOf("android.widget.ImageView", null, "boolean", "int", "int"))
                returnType("void")
                addInvoke { declaredClass("android.widget.ImageView"); name("setImageDrawable") }
                addInvoke {
                    declaredClass("com.bilibili.lib.image2.DecodedImageAcquireRequestBuilder")
                    name("url"); paramTypes("java.lang.String")
                }
            }
        }
        val model = paint.paramTypeNames[1]
        val reads = paint.usingFields.filter { it.usingType.isRead() && it.field.className == model }
            .map { it.field }
        val glyph = reads.distinctBy { it.descriptor }.single { it.typeName == Drawable::class.java.name }
            .getFieldInstance(dex.loader).apply { isAccessible = true }
        val urls = reads.filter { it.typeName == String::class.java.name }
        // The renderer checks both URLs, then selects the active URL on the true branch.
        val urlSelection = paint.opNames.dropWhile { it.startsWith("move-object") }.drop(3).take(11)
        val fields = if (urls.size == 4 && urls[0].descriptor == urls[3].descriptor &&
            urls[1].descriptor == urls[2].descriptor && urls[0].descriptor != urls[1].descriptor &&
            urlSelection == listOf("iget-object", "invoke-static", "move-result", "if-nez", "iget-object",
                "invoke-static", "move-result", "if-eqz", "goto", "if-eqz", "iget-object")
        ) {
            urls.take(2).map { it.getFieldInstance(dex.loader).apply { isAccessible = true } }
        } else emptyList()
        HookRuntime.log("HOME_TAB_ICONS_READY pairedUrls=${fields.size == 2}")
        return IconFields(glyph, fields.getOrNull(0), fields.getOrNull(1))
    }
    private inner class State(val activity: Activity) {
        val decor = activity.window.decorView
        val handler = Handler(Looper.getMainLooper())
        var resumed = false
        var overlay: HyperHomeOverlay? = null
        val header = HomeTopGlass(activity)
        private var bar: ViewGroup? = null
        private var originalAlpha = 1f
        private var originalAccessibility = 0
        private var updating = false
        private var checked = 0L
        private val startup = HomeStartupGate(0)
        private var behindSplash = false
        private var deferredLabels = false
        private val padding = IdentityHashMap<ViewGroup, Safety>()
        private val margins = IdentityHashMap<View, Int>()
        val tick = object : Runnable {
            override fun run() { if (resumed) { update(); handler.postDelayed(this, 100) } }
        }
        val scroll = ViewTreeObserver.OnScrollChangedListener { burst() }
        val draw = ViewTreeObserver.OnPreDrawListener {
            if (!decor.isShown) return@OnPreDrawListener true
            // Ownership and suppression must not wait for the 100ms tab/material refresh.
            // A bar may be inflated or have its alpha reset by the host between two ticks.
            val native = find(decor, "bottom_navigation") as? ViewGroup
            if (resumed && (native !== bar || overlay == null || !eligible() ||
                    (behindSplash && ready()) || SystemClock.uptimeMillis() - checked > 100)) update()
            if (resumed) header.align(settings.get())
            if (enabled()) bar?.takeIf { it in hidden }?.let { suppress(it) }
            if (resumed) bar?.let { overlay?.collapse(HomeBottomBarHook.collapseFraction(it)) }
            // The host can replace the labels during layout. Allow one pass for
            // their measured anchors and text layers, never two consecutive holds.
            val replaced = header.consumeLabelChange()
            deferredLabels = resumed && replaced && !deferredLabels
            if (deferredLabels) {
                decor.postInvalidateOnAnimation()
                return@OnPreDrawListener false
            }
            val dock = overlay
            if (resumed && !behindSplash && dock != null && !startup.allowFirstDraw(!dock.waitingForFirstFrame)) {
                decor.postInvalidateOnAnimation()
                return@OnPreDrawListener false
            }
            true
        }
        private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()
        // Resolve even missing splash/skin IDs only once per Activity. The host can
        // replace its views during a tab change, so always search the current tree.
        private val resourceIds = mutableMapOf<String, Int>()
        private fun hostId(name: String) = resourceIds.getOrPut(name) {
            activity.resources.externalIdentifier(name, "id", activity.packageName)
        }
        private fun find(root: View, name: String): View? {
            val id = hostId(name)
            return if (id == 0) null else root.findViewById(id)
        }
        private fun enabled(): Boolean = settings.get().b("HOME_GLASS_BOTTOM_BAR") &&
            !activity.isFinishing && !activity.isDestroyed && !activity.isInMultiWindowMode && !activity.isInPictureInPictureMode &&
            activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        private fun eligible(): Boolean = resumed && enabled()
        private fun suppress(native: ViewGroup) {
            if (hidden.add(native)) {
                originalAlpha = native.alpha
                originalAccessibility = native.importantForAccessibility
            }
            if (native.alpha != 0f) native.alpha = 0f
            native.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        private fun ready(): Boolean {
            val covered = homeSplashVisible { find(decor, it) }
            return startup.update(SystemClock.uptimeMillis(), covered, !resumed)
        }
        fun update() {
            // During unlock onResume may precede visibility of the retained window.
            if (updating || !resumed || (decor.isAttachedToWindow && !decor.isShown)) return
            updating = true; checked = SystemClock.uptimeMillis()
            try {
                val config = settings.get(); SoftGlassRuntime.update(config)
                val native = find(decor, "bottom_navigation") as? ViewGroup
                if (!HostHome.matches(activity)) {
                    // Before DexKit finishes, require both the launcher and the known native tab hierarchy.
                    if (HostHome.activity != null || activity.javaClass.name != launcher ||
                        native?.javaClass?.name != "com.bilibili.lib.homepage.widget.TabHost" ||
                        find(native, "container") !is ViewGroup) {
                        restore()
                        return
                    }
                }
                header.update(config)
                if (!eligible()) { restore(); return }
                if (native == null || !native.isShown) { restore(); return }
                if (bar !== native) { restore(); bar = native }
                // Retain the genuine properties while waiting for layout or the launch cover.
                // The same owner continues into the permanent dock, so no visible handoff occurs.
                suppress(native)
                val controls = find(native, "container") as? ViewGroup
                if (controls == null || native.width == 0) { overlay?.visible(false); return }
                val insets = decor.rootWindowInsets
                if (insets == null || insets.isVisible(WindowInsets.Type.ime())) { overlay?.visible(false); return }
                // Measure the same overlay under the launch cover. Only its visibility changes on exit.
                behindSplash = !ready()
                val entries = read(native, controls, config) ?: run {
                    decor.postInvalidateOnAnimation()
                    return
                }
                val actionKey = config.s("HOME_GLASS_ACTION")
                val detached = if (actionKey == "search") searchAction else entries.firstOrNull { it.key == actionKey }
                val tabs = entries.filter { it !== detached }
                if (entries.count { it.key != "publish" } < 2 || tabs.none { it.key != "publish" }) {
                    if (behindSplash) overlay?.visible(false) else restore()
                    return
                }
                if (overlay == null) {
                    overlay = HyperHomeOverlay(activity)
                }
                val safe = maxOf(insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                    insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
                val recipe = SoftGlassParameters.from(config)
                val height=recipe.geometryFor(com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets.HOME).heightDp.takeIf { it>0f } ?: 54f
                val dark = try { Reflector.callStaticMethod(Class.forName("com.bilibili.lib.ui.util.MultipleThemeUtils", false, activity.classLoader), "isNightTheme", activity) == true }
                    catch (_: Exception) { activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
                overlay!!.bind(tabs, detached, dark, config)
                overlay!!.layout(safe, recipe.lift, height)
                overlay!!.collapse(HomeBottomBarHook.collapseFraction(native))
                overlay!!.interactive(!behindSplash && decor.hasWindowFocus())
                overlay!!.visible(!behindSplash)
                if (behindSplash) return
                suppress(native)
                extend(native, safe + ((height+4f+12f+recipe.lift)*activity.resources.displayMetrics.density).toInt())
                FeatureProbe.HOME_BOTTOM.applied()
            } catch (failure: Throwable) {
                FeatureProbe.HOME_BOTTOM.failed("布局失败")
                restore(); HookRuntime.log("[BiliCharm] SOFT_GLASS_HOME_BYPASS "+failure.javaClass.simpleName+": "+failure.message)
            } finally { updating = false }
        }
        // The periodic refresh must not enumerate the full View hierarchy's methods.
        // Cache accessors only. Selection, models and layout managers remain live.
        private val searchAction = SoftDockItem("search", BottomBarPolicy.name("search"), null) {
            if (!eligible() || !decor.hasWindowFocus()) return@SoftDockItem
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                "bilibili://search".toUri()).setPackage(activity.packageName)
            runCatching { activity.startActivity(intent) }.onFailure {
                HookRuntime.log("HOME_SEARCH_UNAVAILABLE: $it")
            }
        }

        private val getters = Reflector.GetterCache()

        private fun read(native: ViewGroup, controls: ViewGroup, config: Config): List<SoftDockItem>? {
            val models = try { getters.read(native,"getTabs") as? List<*> } catch (_: Exception) { null }
            val selected = try { (getters.read(native,"getCurrentItem") as Number).toInt() } catch (_: Exception) { -1 }
            val current = selected.takeIf { it in 0 until controls.childCount }
            val out = ArrayList<SoftDockItem>()
            for (i in 0 until minOf(controls.childCount, 8)) {
                val source=controls.getChildAt(i)
                if (source.visibility != View.VISIBLE || source.width <= 0) continue
                val label=find(source,"tab_text") as? TextView
                val publish=find(source,"home_publish_icon")?.takeIf { it.isVisible && it.width > 0 }
                val name=if (publish != null) "发布" else label?.text?.toString().orEmpty()
                if (name.isBlank()) continue
                val key=BottomBarPolicy.key(name)
                val model=models?.getOrNull(i)
                val glyph = runCatching { model?.let { iconFields?.glyph?.get(it) as? Drawable } }.getOrNull()
                val nativeIcon = resolveNativeIcon(source) ?: glyph?.let { drawable -> ImageView(activity).apply { setImageDrawable(drawable) } }
                val icon = nativeIcon?.drawable ?: glyph
                val defaultIcons = runCatching { model?.let { iconFields?.urls(it) } }.getOrNull()
                val badge = HomeBadges.label(find(source,"bili_badge_view"))
                out.add(SoftDockItem(key,name,icon,badge,source.isEnabled,
                    publish == null && (if (current != null) current == i else source.isSelected || label?.isSelected == true),
                    source, nativeIcon,defaultIcons) {
                    if (!eligible() || !decor.hasWindowFocus()) return@SoftDockItem
                    forwarding=true
                    try {
                        if (publish == null) source.performClick() else {
                            val now=SystemClock.uptimeMillis()
                            val down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,publish.width/2f,publish.height/2f,0)
                            val up=MotionEvent.obtain(now,now+16,MotionEvent.ACTION_UP,publish.width/2f,publish.height/2f,0)
                            try { publish.dispatchTouchEvent(down); publish.dispatchTouchEvent(up) } finally { down.recycle(); up.recycle() }
                        }
                        burst(); handler.post { update() }
                    } finally { forwarding=false }
                })
            }
            // Resolve before customization: the active page may deliberately be hidden or detached.
            if (config.s("HOME_GLASS_ICON_STYLE") == "bilibili_default" &&
                !startup.selectionReady(SystemClock.uptimeMillis(), out.any { it.selected })) return null
            if (out.size >= 2) BottomBarPolicy.available=out.map { it.key }.toMutableList()
            if (!config.b("HOME_GLASS_CUSTOM_ITEMS")) return out
            val order=BottomBarPolicy.visible(config,true)
            val chosen=out.filter { it.key.startsWith("native:") || it.key in order || it.key == config.s("HOME_GLASS_ACTION") }.sortedBy { BottomBarPolicy.rank(order,it.key) }
            return if (chosen.count { it.key != "publish" } >= 2) chosen else out
        }
        private fun resolveNativeIcon(source: View): ImageView? {
            fun usable(view: ImageView?) = view != null && view.isVisible && view.alpha > .01f &&
                view.width >= dp(16) && view.height >= dp(16) && (view.drawable != null || view.background != null)
            (find(source,"tab_icon") as? ImageView)?.takeIf(::usable)?.let { return it }
            fun visibleImage(view: View): ImageView? {
                if(view.visibility != View.VISIBLE || view.alpha <= .01f) return null
                if(view is ImageView && usable(view)) return view
                if(view is ViewGroup) for(i in 0 until view.childCount) visibleImage(view.getChildAt(i))?.let { return it }
                return null
            }
            return visibleImage(source)
        }
        fun burst() { overlay?.sourceChanged() }
        private fun extend(native: ViewGroup, required: Int) {
            for (name in listOf("content","content_layout")) {
                val v=find(decor,name) ?: continue
                val p=v.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                if (v !== native && p.bottomMargin in 1..dp(160)) { margins.putIfAbsent(v,p.bottomMargin); p.bottomMargin=0; v.layoutParams=p }
            }
            val seen=Collections.newSetFromMap(IdentityHashMap<ViewGroup,Boolean>())
            fun visit(view: View) {
                if (view === native || !view.isShown) return
                val group=view as? ViewGroup ?: return
                val area=Rect(); if (!view.getGlobalVisibleRect(area)) return
                var vertical=view is ScrollView || view.javaClass.name.contains("NestedScrollView")
                var type: Class<*>?=view.javaClass
                while (type != null) {
                    if (type.name == "androidx.recyclerview.widget.RecyclerView") {
                        vertical=try { getters.read(getters.read(view,"getLayoutManager"),"getOrientation") != 0 } catch (_: Exception) { true }; break
                    }
                    type=type.superclass
                }
                if (vertical && area.width() > decor.width*.6f && area.height() > decor.height*.25f) {
                    seen.add(group)
                    padding.getOrPut(group) { Safety(group,view.id == hostId("mine_recycle")) }.apply(required)
                    return
                }
                for (i in 0 until group.childCount) visit(group.getChildAt(i))
            }
            visit(decor)
            val iterator=padding.entries.iterator()
            while (iterator.hasNext()) { val entry=iterator.next(); if (entry.key !in seen) { entry.value.restore(); iterator.remove() } }
        }
        fun restore() {
            behindSplash = false
            overlay?.release(); overlay=null
            bar?.let { if (hidden.remove(it)) { if (it.alpha == 0f) it.alpha=originalAlpha; it.importantForAccessibility=originalAccessibility } }
            bar=null
            padding.values.forEach { it.restore() }; padding.clear()
            margins.forEach { (v, margin) -> (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { if (it.bottomMargin == 0) { it.bottomMargin=margin; v.layoutParams=it } } }; margins.clear()
        }
    }
    private class Safety(val view: ViewGroup, val finite: Boolean) {
        var original=view.paddingBottom
        var last=original
        val clip=view.clipToPadding
        fun apply(required: Int) {
            if (view.paddingBottom != last) original=view.paddingBottom
            last=if (finite) maxOf(original,required) else original+required
            if (view.paddingBottom != last) view.setPadding(view.paddingLeft,view.paddingTop,view.paddingRight,last)
            view.clipToPadding=false
        }
        fun restore() { if (view.paddingBottom == last) view.setPadding(view.paddingLeft,view.paddingTop,view.paddingRight,original); view.clipToPadding=clip }
    }
    companion object {
        private val hidden=Collections.newSetFromMap(WeakHashMap<View,Boolean>())
        @JvmStatic fun nativeSuppressed(bar: View)=bar in hidden
    }
}

internal fun homeSplashVisible(find: (String) -> View?): Boolean = listOf("splash_layout", "splash_container", "splash_view", "startup_page", "brand_splash", "full_brand_splash").any { name ->
    val view = find(name) ?: return@any false
    if (!view.isShown || view.height <= 0) return@any false
    var ancestor: View? = view
    while (ancestor != null) {
        if (ancestor.alpha <= .01f) return@any false
        ancestor = ancestor.parent as? View
    }
    view.getGlobalVisibleRect(Rect())
}
