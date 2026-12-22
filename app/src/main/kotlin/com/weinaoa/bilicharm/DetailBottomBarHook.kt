/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.*
import android.content.res.Configuration
import android.graphics.Rect
import android.os.*
import android.view.*
import java.util.*
import java.util.function.Supplier
import androidx.core.view.size

/**

 * Detail list scrolling drives both the native toolbar and its floating presentation.

 */
class DetailBottomBarHook {
    private lateinit var settings: Supplier<Config>

    private val states: MutableMap<Activity, State> = WeakHashMap()
    private val storySheets = IdentityHashMap<View, State>()

    constructor(settings: Supplier<Config>) {
        this.settings = settings
    }

    @Throws(Exception::class)
    fun install(application: Application) {
        var loader: ClassLoader = application.getClassLoader()
        // Story comments receive touch in a separate window. Observe only the
        // verified sheet, leaving the player and the editor's Dialog alone.
        runCatching {
            Reflector.findAndHookMethod(Dialog::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    if (storySheets.isEmpty()) return
                    val root = (p.thisObject as Dialog).window?.peekDecorView() ?: return
                    storySheets[root]?.touch(p.args[0] as MotionEvent)
                }
            })
        }.onFailure { HookRuntime.log("STORY_COMMENT_TOUCH_UNAVAILABLE: $it") }
        Reflector.findAndHookMethod(Activity::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                var s: State? = states.get(p.thisObject)
                if ((s != null)) {
                    (s)!!.touch((p.args[0] as MotionEvent))
                }
            }
        })
        try {
            Reflector.findAndHookMethod(Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader), "dispatchOnScrolled", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    scrolled((p.thisObject as View), (p.args[1] as Int))
                }
            })
        } catch (unavailable: ReflectiveOperationException) {
            HookRuntime.log("[BiliCharm] DETAIL_RECYCLER_SCROLL_UNAVAILABLE")
        }
        for (type in arrayOf("android.widget.ScrollView", "androidx.core.widget.NestedScrollView")) {

            try {
                Reflector.findAndHookMethod(Class.forName(type, false, loader), "onScrollChanged", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, object : MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        scrolled((p.thisObject as View), ((p.args[1] as Int) - (p.args[3] as Int)))
                    }
                })
            } catch (unavailable: ReflectiveOperationException) {
                HookRuntime.log(("[BiliCharm] DETAIL_SCROLL_UNAVAILABLE " + type))
            }
        }
        Reflector.findAndHookMethod(View::class.java, "onScrollChanged", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.thisObject!!.javaClass.getName().equals(OPUS_SCROLL)) {
                    scrolled((p.thisObject as View), ((p.args[1] as Int) - (p.args[3] as Int)))
                }
            }
        })
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) {
                if (HostHome.matches(a)) {
                    return
                }
                var s: State = State(a)
                states.put(a, s)
                (s)!!.decor.getViewTreeObserver().addOnPreDrawListener((s)!!.draw)
            }
            override fun onActivityResumed(a: Activity) {
                var s: State? = states.get(a)
                if ((s != null)) {
                    (s)!!.resumed = true
                    (s)!!.handler.removeCallbacks((s)!!.tick)
                    (s)!!.handler.post((s)!!.tick)
                }
            }
            override fun onActivityPaused(a: Activity) {
                var s: State? = states.get(a)
                if ((s != null)) {
                    (s)!!.resumed = false
                    (s)!!.handler.removeCallbacks((s)!!.tick)
                    s.pause()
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

            }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {

            }
        })
    }

    internal fun attachStory(activity: Activity, decor: View) {
        storySheets.getOrPut(decor) {
            State(activity, decor, DetailFloatingBarHook.CommentInputs(activity, decor, story = true))
                .apply { resumed = true }
        }
    }

    internal fun updateStory(decor: View) {
        storySheets[decor]?.update(false)
    }

    internal fun detachStory(decor: View) {
        storySheets.remove(decor)?.restore()
    }

    private fun scrolled(view: View, dy: Int) {
        if (((dy == 0) || !(settings.get())!!.b("HOME_HIDE_BOTTOM_BAR"))) {
            return
        }
        val root = view.rootView
        storySheets[root]?.let {
            it.scrolled(view, dy)
            return
        }
        for (s in states.values) {

            if (root === s.decor) {
                (s)!!.scrolled(view, dy)
                break
            }
        }
    }

    private inner class State(
        val activity: Activity,
        val decor: View = activity.window.decorView,
        private val storyInputs: DetailFloatingBarHook.CommentInputs? = null,
    ) {

        @JvmField val handler: Handler = Handler(Looper.getMainLooper())

        @JvmField val scroll: DetailBarScroll = DetailBarScroll()

        @JvmField var opusId: Int = 0
        @JvmField var commentsId: Int = 0

        @JvmField val draw: ViewTreeObserver.OnPreDrawListener = ViewTreeObserver.OnPreDrawListener(lambda@ { update(false)
            return@lambda true })

        @JvmField val tick: Runnable = object : Runnable {
            override fun run() {
                update(true)
                if (resumed) {
                    handler.postDelayed(this, 100)
                }
            }
        }

        @JvmField var bar: ViewGroup? = null

        @JvmField var surface: View? = null

        @JvmField var viewport: DetailScrollViewport? = null

        @JvmField var resumed: Boolean = false
        @JvmField var changing: Boolean = false
        @JvmField var applied: Boolean = false

        @JvmField var checked: Long = 0L

        @JvmField var originalTranslation: Float = 0F
        @JvmField var lastTranslation: Float = 0F
        private var storyOverflow = 0
        @JvmField var originalAlpha: Float = 0F
        @JvmField var lastAlpha: Float = 0F

        @JvmField var originalAccessibility: Int = 0

        init {
            opusId = id("opus_nested_scroll")
            commentsId = id("cmt3_recycler")
        }

        fun id(name: String): Int {
            return activity.getResources().externalIdentifier(name, "id", "tv.danmaku.bili")
        }

        fun eligible(): Boolean {
            if (!resumed || !settings.get()!!.b("HOME_HIDE_BOTTOM_BAR") || activity.isFinishing() || activity.isDestroyed() || activity.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT || activity.isInMultiWindowMode || activity.isInPictureInPictureMode) {
                return false
            }
            var insets: WindowInsets? = decor.getRootWindowInsets()
            if ((insets == null)) {
                return true
            }
            if ((Build.VERSION.SDK_INT >= 30)) {
                return !(insets)!!.isVisible(WindowInsets.Type.ime())
            }
            return ((insets)!!.getSystemWindowInsetBottom() <= ((insets)!!.getStableInsetBottom() + (80 * activity.getResources().getDisplayMetrics().density)))
        }

        fun visibleContent(view: View, id: Int): View? {
            if (((id == 0) || !view.isShown())) {
                return null
            }
            if ((view.getId() == id)) {
                return view
            }
            val group = view as? ViewGroup
            if (group != null) {
                run {
                    var i: Int = ((group)!!.size - 1)
                    while ((i >= 0)) {
                        var found: View? = visibleContent((group)!!.getChildAt(i), id)
                        if ((found != null)) {
                            return found
                        }
                        i--
                    }
                }
            }
            return null
        }

        fun update(force: Boolean) {
            if (!resumed || changing) {
                return
            }
            if (!eligible()) {
                restore()
                return
            }
            // System screenshot controls take focus without leaving the page.
            // Keep its current collapse fraction instead of resetting it.
            if (!decor.hasWindowFocus()) {
                return
            }
            var now: Long = SystemClock.uptimeMillis()
            // The viewport extension can relayout the sheet in the next frame.
            if (!force && now - checked < 100 && (!applied || storyOverflow == nativeOverflow())) {
                return
            }
            changing = true
            checked = now
            try {
                val next = if (storyInputs != null) storyInputs.current()
                    else DetailFloatingBarHook.findBar(activity, decor)
                if ((next !== bar)) {
                    restore()
                    bar = next
                }
                if ((bar == null)) {
                    return
                }
                var video: Boolean = ((bar)!!.getId() == id("cmt3_fake_input_bar_container"))
                var nextSurface = if (storyInputs != null) storyInputs.list?.takeIf { it.isShown }
                    else visibleContent(decor, if (video) commentsId else opusId)
                if (((nextSurface == null) && !video)) {
                    nextSurface = visibleContent(decor, commentsId)
                }
                if ((surface !== nextSurface)) {
                    restoreNative()
                    surface = nextSurface
                    scroll.bind(surface)
                }
                if ((surface == null)) {
                    restore()
                    return
                }
                apply()
            } catch (error: Throwable) {
                restore()
                HookRuntime.log(("[BiliCharm] DETAIL_BOTTOM_BAR_BYPASS " + error.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
        }

        fun touch(event: MotionEvent) {
            var action: Int = event.getActionMasked()
            if (((action != MotionEvent.ACTION_DOWN) && (action != MotionEvent.ACTION_MOVE))) {
                return
            }
            update((action == MotionEvent.ACTION_DOWN))
            if (((surface == null) || !eligible() || !decor.hasWindowFocus())) {
                return
            }
            val bounds = Rect()
            if (surface!!.getGlobalVisibleRect(bounds) && bounds.contains(event.x.toInt(), event.y.toInt())) {
                scroll.touch(SystemClock.uptimeMillis())
            }
        }

        fun belongs(view: View): Boolean {
            run {
                var current: View? = view
                while ((current != null)) {
                    if ((current === surface)) {
                        return true
                    }
                    var parent: ViewParent? = current!!.getParent()
                    current = (if (parent is View) (parent as View) else null)

                }
            }
            return false
        }

        fun scrolled(view: View, dy: Int) {
            update(false)
            if ((((((bar == null) || (surface == null)) || !view.isShown()) || !belongs(view)) || !eligible() || !decor.hasWindowFocus())) {
                return
            }
            var atTop: Boolean = (!view.canScrollVertically(-1) && !(surface)!!.canScrollVertically(-1))
            scroll.scrolled(dy, (bar)!!.getHeight(), atTop, SystemClock.uptimeMillis())
            apply()
        }

        private fun nativeOverflow(): Int {
            if (storyInputs == null) return 0
            val input = bar ?: return 0
            val parent = input.parent as? ViewGroup ?: return 0
            return storyInputOverflow(input.bottom, input.height, parent.height - parent.paddingBottom)
        }

        fun apply() {
            if ((bar == null)) {
                return
            }
            var fraction: Float = scroll.fraction()
            if (((Build.VERSION.SDK_INT >= 33) && (settings.get())!!.floatingDetail(activity.javaClass.name))) {
                restoreViewport()
                restoreNative()
            } else {
                if (!applied) {
                    originalTranslation = (bar)!!.getTranslationY()
                    originalAlpha = (bar)!!.getAlpha()
                    originalAccessibility = (bar)!!.getImportantForAccessibility()
                    applied = true
                } else {
                    if ((Math.abs(((bar)!!.getTranslationY() - lastTranslation)) > .5F)) {
                        originalTranslation = (bar)!!.getTranslationY()
                    }
                    if ((Math.abs(((bar)!!.getAlpha() - lastAlpha)) > .0001F)) {
                        originalAlpha = (bar)!!.getAlpha()
                    }
                }
                var distance: Float = (fraction * (bar)!!.getHeight())
                // Keep the uncollapsed input inside the extended comment page.
                // Only the scroll distance is subtracted when reserving the last row.
                storyOverflow = nativeOverflow()
                lastTranslation = originalTranslation - storyOverflow + distance
                lastAlpha = (originalAlpha * HomeBarSync.opacity(fraction))
                if ((Math.abs(((bar)!!.getTranslationY() - lastTranslation)) > .01F)) {
                    (bar)!!.setTranslationY(lastTranslation)
                }
                if ((Math.abs(((bar)!!.getAlpha() - lastAlpha)) > .0001F)) {
                    (bar)!!.setAlpha(lastAlpha)
                }
                translations.put(bar!!, distance)
                if ((viewport == null)) {
                    viewport = DetailScrollViewport(activity, bar!!, decor)
                }
                (viewport)!!.apply()
                var accessibility: Int = (if ((fraction >= .999F)) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else originalAccessibility)
                if (((bar)!!.getImportantForAccessibility() != accessibility)) {
                    (bar)!!.setImportantForAccessibility(accessibility)
                }
            }
            fractions.put(bar!!, fraction)
            if (fraction >= .999f) FeatureProbe.SCROLL.applied()
        }

        fun restoreViewport() {
            if ((viewport != null)) {
                (viewport)!!.restore()
                viewport = null
            }
        }

        fun restoreNative() {
            restoreViewport()
            if ((bar != null)) {
                translations.remove(bar!!)
            }
            if ((!applied || (bar == null))) {
                return
            }
            if ((Math.abs(((bar)!!.getTranslationY() - lastTranslation)) < .5F)) {
                (bar)!!.setTranslationY(originalTranslation)
            }
            if ((Math.abs(((bar)!!.getAlpha() - lastAlpha)) < .0001F)) {
                (bar)!!.setAlpha(originalAlpha)
            }
            if (((bar)!!.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)) {
                (bar)!!.setImportantForAccessibility(originalAccessibility)
            }
            applied = false
        }

        fun pause() {
            // Keep the floating dock at its current position underneath another Activity.
            if (bar?.let { fractions.containsKey(it) } == true && !applied) scroll.pause()
            else restore()
        }

        fun restore() {
            restoreNative()
            if ((bar != null)) {
                fractions.remove(bar!!)
            }
            scroll.bind(null)
            surface = null
            bar = null
        }
    }

    companion object {
        private val fractions: MutableMap<View, Float> = WeakHashMap()
        private val translations: MutableMap<View, Float> = WeakHashMap()

        private val OPUS_SCROLL: String = "com.bilibili.bplus.followinglist.page.opus.OpusNestedScrollParent"

        @JvmStatic fun collapseFraction(bar: View): Float {
            return fractions.getOrDefault(bar, 0F)
        }

        @JvmStatic fun managed(bar: View): Boolean {
            return fractions.containsKey(bar)
        }

        @JvmStatic fun translation(bar: View): Float {
            return translations.getOrDefault(bar, 0F)
        }
    }
}
