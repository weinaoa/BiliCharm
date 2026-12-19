// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.webkit.WebView
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets
import org.json.JSONObject
import org.json.JSONTokener
import java.util.function.Supplier

/** The legacy column reader owns its footer and actions in its article WebView. */
@RequiresApi(33)
internal class ColumnFloatingDockHook(private val settings: Supplier<Config>) : HookActivityLifecycle() {
    private val handler = Handler(Looper.getMainLooper())
    private var readerClass: Class<*>? = null
    private var current: Reader? = null

    fun install(application: Application, dex: HostDex): Boolean {
        val owner = dex.optionalMethod("column WebView reader") {
            matcher {
                declaredClass(ColumnReaderPage.activityName)
                name("onCreate")
                paramTypes("android.os.Bundle")
                usingStrings("setting_column_detail_text_size", "cvId", "articleSlide")
            }
        } ?: return false
        readerClass = owner.getMethodInstance(dex.loader).declaringClass
        application.registerActivityLifecycleCallbacks(this)
        Reflector.findAndHookMethod(Activity::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                current?.takeIf { it.activity === param.thisObject }?.touch(param.args[0] as MotionEvent)
            }
        })
        return true
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass != readerClass) return
        if (current?.activity !== activity) {
            current?.stop()
            current = Reader(activity)
        }
        current?.let { handler.post(it) }
    }

    override fun onActivityPaused(activity: Activity) {
        current?.takeIf { it.activity === activity }?.pause()
    }

    override fun onActivityStopped(activity: Activity) {
        current?.takeIf { it.activity === activity }?.let {
            current = null
            it.stop()
        }
    }

    private inner class Reader(val activity: Activity) : Runnable {
        private val decor = activity.window.decorView
        private val scroll = TouchedListScroll(ViewConfiguration.get(activity).scaledTouchSlop)
        private val locations = IntArray(2)
        private var web: WebView? = null
        private var overlay: FloatingDockOverlay? = null
        private var dock: SoftDetailDock? = null
        private var actions = emptyList<SoftDetailAction>()
        private var awaiting = false
        private var generation = 0
        private var lastY = 0
        private var collapse = 0f
        private var hideOnScroll = false
        private var obscured = false
        private var reported = false
        private val clicks: Map<String, () -> Unit> = keys.associateWith { key ->
            {
                val page = web
                if (current === this && dock != null && page != null && ColumnReaderPage.find(activity, decor) === page) {
                    page.evaluateJavascript(script(key), null)
                }
            }
        }
        private val scrolling = ViewTreeObserver.OnScrollChangedListener {
            val page = web ?: return@OnScrollChangedListener
            val nextY = page.scrollY
            val dy = nextY - lastY
            lastY = nextY
            if (hideOnScroll && overlay != null && dy != 0) {
                scroll.consumeListDelta(-dy.toFloat(), overlay!!.surface().height) { nextY <= 0 }?.let {
                    collapse = it
                    overlay?.collapse(it)
                }
            }
        }

        override fun run() {
            if (current !== this) return
            runCatching { synchronize() }.onFailure {
                HookRuntime.log("COLUMN_FLOATING_BYPASS: ${it.javaClass.simpleName}")
                bind(null)
            }
            handler.postDelayed(this, if (dock == null) 180L else 360L)
        }

        private fun synchronize() {
            val config = settings.get()
            if (!config.b("DYNAMIC_GLASS_BOTTOM_BAR") || !activity.acceptsPortraitInsets() || activity.hasKeyboardInsets()) {
                bind(null)
                return
            }
            bind(ColumnReaderPage.find(activity, decor))
            val page = web ?: return
            hideOnScroll = config.b("HOME_HIDE_BOTTOM_BAR")
            if (!hideOnScroll && collapse != 0f) {
                scroll.reset()
                collapse = 0f
                overlay?.collapse(0f)
            }
            configure(config)
            if (awaiting) return
            val stamp = generation
            awaiting = true
            val overlap = plannedOverlap(page)
            page.evaluateJavascript(script("present", overlap, collapse < .999f)) { raw ->
                if (current !== this || generation != stamp) return@evaluateJavascript
                awaiting = false
                runCatching { present(page, raw) }.onFailure {
                    HookRuntime.log("COLUMN_FLOATING_INVALID: ${it.javaClass.simpleName}")
                    clearDock()
                }
            }
        }

        private fun present(page: WebView, raw: String?) {
            val result = raw?.let { JSONTokener(it).nextValue() } as? JSONObject
            val rows = result?.optJSONArray("actions")
            if (rows == null || rows.length() != keys.size) {
                if (!reported) {
                    HookRuntime.log("COLUMN_FLOATING_FOOTER_UNAVAILABLE")
                    reported = true
                }
                clearDock()
                return
            }
            reported = false
            obscured = result?.optBoolean("obscured") == true
            actions = keys.mapIndexed { index, key ->
                val action = rows.getJSONObject(index)
                val tint = action.optString("tint").split(",").mapNotNull(String::toIntOrNull)
                    .takeIf { it.size == 3 }?.let { android.graphics.Color.rgb(it[0], it[1], it[2]) }
                SoftDetailAction(page, null, -1, Rect(), action.getString("label"),
                    action.getBoolean("selected"), true, selectedAccent = tint, click = clicks.getValue(key))
            }
            if (dock == null) {
                val layer = FloatingDockOverlay(activity)
                overlay = layer
                dock = SoftDetailDock(activity, page, layer.content(), dynamic = true, composeActions = { actions }, page = "专栏")
                configure(settings.get())
            }
            overlay?.visible(!obscured)
            dock?.refresh()
        }

        private fun configure(config: Config) {
            val layer = overlay ?: return
            val visible = decor.hasWindowFocus() && !obscured
            val bars = decor.rootWindowInsets
            val safe = bars?.let {
                maxOf(it.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                    it.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
            } ?: 0
            val sides = bars?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val parameters = SoftGlassParameters.from(config)
            val height = parameters.geometryFor(NavigationBarGeometryTargets.DYNAMIC).heightDp.takeIf { it > 0f } ?: 54f
            val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            SoftGlassRuntime.update(config)
            layer.visible(!obscured)
            layer.interactive(visible)
            dock?.layout(sides?.left ?: 0, sides?.right ?: 0, safe, parameters)
            dock?.appearance(dark, config.b("HOME_FLOATING_GLASS_EFFECTS"), FloatingBarColors.selected(activity, config),
                config.s("HOME_GLASS_COLOR_MODE") == "theme")
            layer.layout(safe, parameters.lift, height)
            dock?.sampling(visible && collapse < .999f)
        }

        private fun plannedOverlap(page: WebView): Int {
            page.getLocationOnScreen(locations)
            val bottom = locations[1] + page.height
            decor.getLocationOnScreen(locations)
            val belowPage = (locations[1] + decor.height - bottom).coerceAtLeast(0)
            return (ComposeOpusFloatingDock.plannedHeight(decor, settings.get()) - belowPage).coerceAtLeast(0)
        }

        private fun bind(next: WebView?) {
            if (web === next) return
            generation++
            awaiting = false
            web?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnScrollChangedListener(scrolling)
            clearDock()
            web = next
            lastY = next?.scrollY ?: 0
            reported = false
            next?.viewTreeObserver?.addOnScrollChangedListener(scrolling)
        }

        fun touch(event: MotionEvent) {
            val page = web ?: return
            if (dock == null) return
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                handler.removeCallbacks(this)
                handler.postDelayed(this, 80L)
            }
            if (!hideOnScroll) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (page.containsScreenPoint(event)) scroll.begin(event, page) else scroll.reset()
                MotionEvent.ACTION_CANCEL -> scroll.reset()
                else -> scroll.update(event)
            }
        }

        private fun clearDock() {
            web?.evaluateJavascript(script("restore"), null)
            if (overlay != null) {
                dock?.release()
                overlay?.release()
                dock = null
                overlay = null
            }
            actions = emptyList()
            scroll.reset()
            collapse = 0f
            obscured = false
        }

        fun pause() {
            handler.removeCallbacks(this)
            generation++
            awaiting = false
            overlay?.interactive(false)
        }

        fun stop() {
            handler.removeCallbacks(this)
            bind(null)
        }
    }

    private companion object {
        val keys = listOf("say", "share", "reply", "fav", "like")

        fun script(operation: String, coveredPx: Int = 0, expanded: Boolean = false) = """
            ((op, covered, expanded) => {
                if (location.origin !== "https://www.bilibili.com" || location.pathname !== "/read/native") return null;
                const styleId = "bilicharm-column-dock";
                const tailId = "bilicharm-column-tail";
                const catalog = document.getElementById("read-list-main");
                const toc = catalog?.querySelector(".read-list-btn");
                const clean = () => {
                    document.getElementById(styleId)?.remove();
                    document.getElementById(tailId)?.remove();
                    document.querySelector(".outside-tabbar-box[data-bilicharm-floating]")?.removeAttribute("data-bilicharm-floating");
                    toc?.style.removeProperty("--bilicharm-catalog-offset");
                };
                if (op === "restore") { clean(); return null; }
                const bars = document.querySelectorAll(".outside-tabbar-box > #read-tabbar");
                if (bars.length !== 1) { clean(); return null; }
                const bar = bars[0], bounds = bar.getBoundingClientRect();
                const keys = ["say", "share", "reply", "fav", "like"];
                const nodes = keys.map(key => [...bar.querySelectorAll('[data-type="' + key + '"]')]);
                if (bounds.width < innerWidth * .8 || bounds.height <= 0 || nodes.some(items =>
                    items.length !== 1 || items[0].getBoundingClientRect().width <= 0)) { clean(); return null; }
                const index = keys.indexOf(op);
                if (index >= 0) { nodes[index][0].click(); return true; }
                // See whether the page itself has put a sheet over the footer.
                // Ignore our own visibility rule during the synchronous hit test.
                const sheet = document.getElementById(styleId)?.sheet;
                if (sheet) sheet.disabled = true;
                const y = Math.min(innerHeight - 1, bounds.top + bounds.height / 2);
                const footerCovered = ![.2, .5, .8].some(x =>
                    bar.contains(document.elementFromPoint(bounds.left + bounds.width * x, y)));
                if (sheet) sheet.disabled = false;
                const catalogOpen = catalog && [...catalog.querySelectorAll("div")].some(el => {
                    const rect = el.getBoundingClientRect();
                    if (rect.width < innerWidth * .75 || rect.height < innerHeight * .25 ||
                        rect.top >= innerHeight || rect.bottom <= 0 || !el.textContent.trimStart().startsWith("目录")) return false;
                    const css = getComputedStyle(el);
                    return css.visibility === "visible" && parseFloat(css.opacity) >= .5;
                });
                const obscured = !!catalogOpen || footerCovered;
                const reserve = covered / devicePixelRatio;
                if (op === "present") {
                    let style = document.getElementById(styleId);
                    if (!style) {
                        style = document.createElement("style");
                        style.id = styleId;
                        style.textContent = ".outside-tabbar-box[data-bilicharm-floating]{visibility:hidden!important;pointer-events:none!important}" +
                            "#read-list-main .read-list-btn{translate:0 calc(var(--bilicharm-catalog-offset,0px) - var(--bilicharm-column-nav,0px))}";
                        document.head.appendChild(style);
                    }
                    if (toc) {
                        const previous = parseFloat(toc.style.getPropertyValue("--bilicharm-catalog-offset")) || 0;
                        const bottom = toc.getBoundingClientRect().bottom - previous;
                        const shift = Math.max(0, bottom + 6 - (innerHeight - reserve));
                        const offset = -shift + "px";
                        if (toc.style.getPropertyValue("--bilicharm-catalog-offset") !== offset) {
                            toc.style.setProperty("--bilicharm-catalog-offset", offset);
                        }
                    }
                    bar.parentElement.setAttribute("data-bilicharm-floating", "");
                    const extra = expanded && !obscured ? Math.max(0, reserve - bounds.height) : 0;
                    let tail = document.getElementById(tailId);
                    if (!tail) {
                        tail = document.createElement("div");
                        tail.id = tailId;
                        tail.setAttribute("aria-hidden", "true");
                        document.body.appendChild(tail);
                    }
                    tail.style.height = extra + "px";
                }
                return {obscured, actions:nodes.map(([node], i) => {
                    const icon = node.querySelector("i.tab-icon");
                    const selected = i === 3 && !!icon?.classList.contains("read-icon-tabbar-fav-fill") ||
                        i === 4 && !!icon?.classList.contains("read-icon-tabbar-like-fill");
                    const rgb = selected ? getComputedStyle(icon).color.match(/\d+/g)?.slice(0, 3)?.map(Number) : null;
                    return {label:(node.querySelector(".tab-num")?.textContent || "").trim(), selected,
                        tint:rgb && Math.max(...rgb) - Math.min(...rgb) > 24 ? rgb.join(",") : ""};
                })};
            })("$operation",$coveredPx,$expanded)
        """.trimIndent()
    }
}

/** The pager can have neighbouring article WebViews attached off screen. */
internal object ColumnReaderPage {
    const val activityName = "com.bilibili.column.ui.detail.ColumnDetailActivity"

    fun find(activity: Activity, content: View): WebView? {
        if (activity.javaClass.name != activityName) return null
        val pagerId = activity.resources.externalIdentifier("view_page", "id", activity.packageName)
        if (pagerId == 0) return null
        val pager = content.findViewById<ViewGroup>(pagerId) ?: return null
        val candidates = ArrayList<WebView>(1)
        val bounds = Rect()
        fun visit(view: View) {
            if (!view.isShown || !view.getGlobalVisibleRect(bounds) || bounds.width() < pager.width * .8f) return
            if (view is WebView) {
                val uri = view.url?.toUri()
                if (uri?.scheme == "https" && uri.authority == "www.bilibili.com" && uri.path == "/read/native") {
                    candidates += view
                }
            } else if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(pager)
        return candidates.singleOrNull()
    }
}
