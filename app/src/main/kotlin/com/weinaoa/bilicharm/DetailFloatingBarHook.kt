/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.*
import android.content.res.Configuration
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.*
import java.util.*
import java.util.function.Supplier
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets
import androidx.core.view.isEmpty
import androidx.core.view.size

/**

 * Float native comments and a compact presentation of the Opus toolbar.

 * Business actions remain owned by the host.

 */
class DetailFloatingBarHook {
    private lateinit var settings: Supplier<Config>

    private val states: MutableMap<Activity, State> = WeakHashMap()

    constructor(settings: Supplier<Config>) {
        this.settings = settings
    }

    @androidx.annotation.RequiresApi(33)
    internal fun install(application: Application, dex: HostDex) {
        runCatching { NativeDetailSelectionHook.install(dex) }
            .onFailure { HookRuntime.log("DYNAMIC_SELECTION_UNSUPPORTED: $it") }
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) {
                var s: State = State(a)
                states.put(a, s)
                (s)!!.decor.getViewTreeObserver().addOnPreDrawListener((s)!!.draw)
            }
            override fun onActivityResumed(a: Activity) {
                var s: State? = states.get(a)
                if ((s != null)) {
                    (s)!!.resumed = true
                    (s)!!.handler.post((s)!!.tick)
                }
            }
            override fun onActivityPaused(a: Activity) {
                var s: State? = states.get(a)
                if ((s != null)) {
                    (s)!!.resumed = false
                    (s)!!.handler.removeCallbacks((s)!!.tick)
                    (s)!!.stopCapture()
                }
            }
            override fun onActivityDestroyed(a: Activity) {
                var s: State? = states.remove(a)
                if ((s != null)) {
                    (s)!!.handler.removeCallbacks((s)!!.tick)
                    (s)!!.restore()
                    if ((s)!!.decor.getViewTreeObserver().isAlive()) {
                        (s)!!.decor.getViewTreeObserver().removeOnPreDrawListener((s)!!.draw)
                    }
                }
            }
            override fun onActivityStarted(a: Activity) {

            }
            override fun onActivityStopped(a: Activity) {
                var s: State? = states.get(a)
                if ((s != null)) {
                    (s)!!.stopped()
                }
            }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {

            }
        })
    }

    @androidx.annotation.RequiresApi(33)
    private inner class State {
        lateinit var activity: Activity

        lateinit var decor: View

        @JvmField val handler: Handler = Handler(Looper.getMainLooper())


        @JvmField val draw: ViewTreeObserver.OnPreDrawListener = ViewTreeObserver.OnPreDrawListener(this::beforeDraw)



        @JvmField val tick: Runnable = object : Runnable {
            override fun run() {
                update(false)
                if (resumed) {
                    handler.postDelayed(this, 80)
                }
            }
        }

        @JvmField var bar: ViewGroup? = null

        @JvmField var overlay: FloatingDockOverlay? = null

        @JvmField var compact: CompactDynamicDock? = null

        @JvmField var video: VideoCommentDock? = null

        @JvmField var contentExtension: DetailContentExtension? = null

        @JvmField var resumed: Boolean = false
        @JvmField var changing: Boolean = false
        @JvmField var composeSource: Boolean = false
        @JvmField var effects: Boolean = false

        @JvmField var originalSourceAlpha: Float = 0F
        @JvmField var originalElevation: Float = 0F

        @JvmField var checked: Long = 0L

        private val visibility = DetailDockVisibility()
        private val position = IntArray(2)
        private val videoPager: Boolean

        @JvmField var originalClip: Boolean = false

        constructor(activity: Activity) {
            this.activity = activity
            videoPager = activity.javaClass.name == UNITED_VIDEO || activity.javaClass.name == UNITED_PLAYLIST
            decor = activity.getWindow().getDecorView()
        }

        fun beforeDraw(): Boolean {
            if (!resumed) return true
            var now: Long = SystemClock.uptimeMillis()
            if (((overlay == null) || ((now - checked) >= 100))) {
                update(true)
            }
            if (((overlay != null) && (bar != null))) {
                // The overlay belongs to DecorView, outside the horizontally scrolling pager.
                // Track its source on every draw, including cancelled and reverse drags.
                if (videoPager) {
                    bar!!.getLocationInWindow(position)
                    val left = position[0]
                    decor.getLocationInWindow(position)
                    overlay!!.surface().translationX = (left - position[0]).toFloat()
                }
                if (compact != null || video != null) bar!!.alpha = 0f
                (overlay)!!.collapse(DetailBottomBarHook.collapseFraction(bar!!))
            }
            // Same-window retained nodes follow the native traversal. Cancelling
            // frames here whenever a scrolling list requests layout drops frames.
            return true
        }

        fun dp(n: Int): Int {
            return Math.round((n * activity.getResources().getDisplayMetrics().density))
        }

        fun allowed(): Boolean {
            return ((((((settings.get())!!.b("HOME_GLASS_BOTTOM_BAR") && !activity.isFinishing()) && !activity.isDestroyed()) && (activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT)) && !activity.isInMultiWindowMode()) && !activity.isInPictureInPictureMode())
        }

        fun update(drawn: Boolean) {
            if ((changing || !resumed)) {
                return
            }
            changing = true
            checked = SystemClock.uptimeMillis()
            try {
                if (!allowed()) {
                    restore()
                    return
                }
                val insets = decor.rootWindowInsets ?: return
                // Freeze binding while the editor owns focus/insets. Its own window
                // and the IME cover the dock; keep the same surface underneath, as
                // in the emoji path, instead of abruptly restoring it on return.
                val covered = !visibility.update(
                    insets.isVisible(WindowInsets.Type.ime()), decor.hasWindowFocus())
                if (covered) {
                    stopCapture()
                    overlay?.interactive(false)
                    return
                }
                val next = if (videoPager) findVideoDock(activity, decor) else findBar(activity, decor)
                if ((next !== bar)) {
                    restore()
                    bar = next
                }
                if (((bar == null) || !(bar)!!.isAttachedToWindow())) {
                    return
                }
                if ((overlay == null)) {
                    originalClip = (bar)!!.getClipToOutline()
                    originalElevation = (bar)!!.getElevation()
                    originalSourceAlpha = (bar)!!.getAlpha()
                    overlay = FloatingDockOverlay(activity)
                    composeSource = ((hasProvider(bar!!) || ((bar!!)!!.getId() == activity.getResources().externalIdentifier("opus_bottom_layout", "id", "tv.danmaku.bili"))) || ((bar!!)!!.getId() == activity.getResources().externalIdentifier("lay_action", "id", "tv.danmaku.bili")))
                    (bar)!!.setElevation((0F).toFloat())
                    (bar)!!.setClipToOutline(false)
                    if (composeSource) {
                        presented.add(bar!!)
                        (bar)!!.setAlpha((0F).toFloat())
                    } else {
                        presented.add(bar!!)
                        video = VideoCommentDock(activity, bar!!, (overlay)!!.content(), targetKey())
                        contentExtension = DetailContentExtension(activity, bar!!, decor, video!!.surface(), overlay!!)
                    }
                }
                if ((composeSource && (compact == null))) {
                    if (!CompactDynamicDock.supports(bar!!)) {
                        return
                    }
                    (bar)!!.setAlpha(originalSourceAlpha)
                    compact = CompactDynamicDock(activity, bar!!, (overlay)!!.content())
                    contentExtension = DetailContentExtension(activity, bar!!, decor, (compact)!!.surface(), overlay!!)
                }
                val safe = maxOf(insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                    insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
                val sides = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val config=settings.get()
                SoftGlassRuntime.update(config)
                val parameters=SoftGlassParameters.from(config)
                val geometry=parameters.geometryFor(targetKey())
                compact?.layout(sides.left,sides.right,safe,parameters)
                video?.layout(sides.left,sides.right,safe,parameters)
                (overlay)!!.collapse(DetailBottomBarHook.collapseFraction(bar!!))
                (overlay)!!.interactive(decor.hasWindowFocus())
                (overlay)!!.visible(true)
                var dark: Boolean = (((activity.getResources().getConfiguration().uiMode and Configuration.UI_MODE_NIGHT_MASK)) == Configuration.UI_MODE_NIGHT_YES)
                try {
                    dark = true.equals(Reflector.callStaticMethod(Class.forName("com.bilibili.lib.ui.util.MultipleThemeUtils", false, activity.getClassLoader()), "isNightTheme", activity))
                } catch (ignored: Exception) {

                }
                effects = config.b("HOME_FLOATING_GLASS_EFFECTS")
                var selectedColor: Int = FloatingBarColors.selected(activity, config)
                if ((compact != null)) {
                    (compact)!!.appearance(dark, effects, selectedColor,config.s("HOME_GLASS_COLOR_MODE")=="theme")
                    (compact)!!.sync()
                } else {
                    (video)!!.appearance(dark, effects)
                }
                overlay!!.layout(safe, parameters.lift, geometry.heightDp.takeIf { it > 0f } ?: 54f)
                contentExtension!!.apply()
                compact?.sampling(true); video?.sampling(true)
            } catch (error: Throwable) {
                restore()
                android.util.Log.w("BiliCharm", "DETAIL_FLOATING_BYPASS", error)
                HookRuntime.log(("[BiliCharm] DETAIL_FLOATING_BYPASS " + error.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
        }

        fun hasProvider(view: View): Boolean {
            if ((view.getAccessibilityNodeProvider() != null)) {
                return true
            }
            val group = view as? ViewGroup
            if (group != null) {
                run {
                    var i: Int = 0
                    while ((i < (group)!!.size)) {
                        if (hasProvider((group)!!.getChildAt(i))) {
                            return true
                        }
                        i++
                    }
                }
            }
            return false
        }

        private fun targetKey(): String {
            val opus=activity.resources.externalIdentifier("opus_nested_scroll","id",activity.packageName)
            return if(composeSource || opus!=0 && decor.findViewById<View>(opus)!=null)
                NavigationBarGeometryTargets.DYNAMIC else NavigationBarGeometryTargets.VIDEO
        }

        fun stopCapture() { compact?.sampling(false); video?.sampling(false) }

        fun stopped() {
            stopCapture()
            if ((overlay != null)) {
                (overlay)!!.visible(false)
            }
        }

        fun restore() {
            visibility.reset()
            stopCapture()
            if ((overlay == null)) {
                bar = null
                return
            }
            if ((contentExtension != null)) {
                (contentExtension)!!.restore()
                contentExtension = null
            }
            if ((compact != null)) {
                (compact)!!.release()
                compact = null
            } else {
                if (composeSource) {
                    (bar)!!.setAlpha(originalSourceAlpha)
                }
            }
            if ((video != null)) {
                (video)!!.release()
                video = null
            }
            presented.remove(bar!!)
            composeSource = false
            (bar)!!.setClipToOutline(originalClip)
            (bar)!!.setElevation(originalElevation)
            (overlay)!!.release()
            overlay = null
            bar = null
        }
    }

    companion object {
        private val presented: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

        // The reply sheet is a sibling of the pager. Both inputs remain attached and
        // share IDs, so resolve the visible sheet before consulting the selected tab.
        private fun replyPage(activity: Activity, root: View): ViewGroup? {
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val panel = root.findViewById<View>(id("fl_tab_pager_container")) as? ViewGroup ?: return null
            if (!panel.isShown || panel.isEmpty()) return null
            val title = panel.findViewById<View>(id("cmt3_page_title_container")) ?: return null
            val page = title.parent as? ViewGroup ?: return null
            return page.takeIf { it.isShown && it.getGlobalVisibleRect(Rect()) &&
                it.findViewById<View>(id("cmt3_recycler")) != null }
        }

        private fun videoInput(activity: Activity, root: View, page: ViewGroup): ViewGroup? {
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val inputId = id("cmt3_fake_input_bar_container")
            val source = page.findViewById<View>(inputId) as? ViewGroup ?: return null
            if (source.findViewById<View>(id("input")) == null || source.findViewById<View>(id("emotion")) == null) return null
            return visibleBar(source, root, mutableSetOf(inputId), activity.resources.displayMetrics.density)
        }

        // currentItem still points to the introduction throughout a drag.
        private fun findVideoDock(activity: Activity, root: View): ViewGroup? {
            replyPage(activity, root)?.let { return videoInput(activity, root, it) }
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val pager = root.findViewById<View>(id("pager")) as? ViewGroup ?: return findBar(activity, root)
            val page = pager.findViewById<View>(id("comment_container")) as? ViewGroup ?: return findBar(activity, root)
            if (!page.isShown || !page.getGlobalVisibleRect(Rect())) return null
            return videoInput(activity, root, page)
        }

        @JvmStatic fun findBar(activity: Activity, root: View): ViewGroup? {
            if (HostHome.matches(activity)) {
                return null
            }
            val activityName = activity.javaClass.name
            if (activityName == UNITED_VIDEO || activityName == UNITED_PLAYLIST) {
                replyPage(activity, root)?.let { return videoInput(activity, root, it) }
                var pagerId: Int = activity.getResources().externalIdentifier("pager", "id", "tv.danmaku.bili")
                var pager: View? = (if ((pagerId == 0)) null else root.findViewById(pagerId))
                if ((pager != null)) {
                    try {
                        var current: Any? = (pager)!!.javaClass.getMethod("getCurrentItem").invoke(pager)
                        val page = current as? Number
                        if ((page != null && ((page)!!.toInt() != 1))) {
                            return null
                        }
                    } catch (unavailable: ReflectiveOperationException) {

                    }
                }
            }
            var ids: MutableSet<Int> = HashSet()
            for (name in arrayOf("cmt3_fake_input_bar_container", "opus_bottom_layout", "lay_action")) {

                var id: Int = activity.getResources().externalIdentifier(name, "id", "tv.danmaku.bili")
                if ((id != 0)) {
                    ids.add(id)
                }
            }
            return visibleBar(root, root, ids, activity.getResources().getDisplayMetrics().density)
        }

        @JvmStatic fun visibleBar(view: View, root: View, ids: MutableSet<Int>, density: Float): ViewGroup? {
            if ((!view.isShown() || (((view.getAlpha() <= .01F) && !presented.contains(view)) && !DetailBottomBarHook.managed(view)))) {
                return null
            }
            val group = view as? ViewGroup
            if (group != null) {
                if ((((ids.contains(view.getId()) && (view.getWidth() > (root.getWidth() * .65))) && (view.getHeight() >= (24 * density))) && (view.getHeight() < (180 * density)))) {
                    var at: IntArray = IntArray(2)
                    view.getLocationInWindow(at)
                    var visible: Rect = Rect()
                    var nativeTop: Float = (at[1] - DetailBottomBarHook.translation(view))
                    var collapsed: Boolean = (DetailBottomBarHook.collapseFraction(view) > 0)
                    if ((((nativeTop > (root.getHeight() * .65)) && ((nativeTop + view.getHeight()) <= (root.getHeight() + 1))) && ((collapsed || (view.getGlobalVisibleRect(visible) && (visible.height() >= (view.getHeight() * .8))))))) {
                        return group
                    }
                }
                run {
                    var i: Int = ((group)!!.size - 1)
                    while ((i >= 0)) {
                        var found: ViewGroup? = visibleBar((group)!!.getChildAt(i), root, ids, density)
                        if ((found != null)) {
                            return found
                        }
                        i--
                    }
                }
            }
            return null
        }
    }
}
