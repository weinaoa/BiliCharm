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
        StartupActivities.attach(application, object : Application.ActivityLifecycleCallbacks {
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
                    s.stopCapture()
                    s.overlay?.interactive(false)
                }
            }
            override fun onActivityDestroyed(a: Activity) {
                var s: State? = states.remove(a)
                if ((s != null)) {
                    (s)!!.handler.removeCallbacks((s)!!.tick)
                    s.header?.clear()
                    (s)!!.restore()
                    if ((s)!!.decor.getViewTreeObserver().isAlive()) {
                        (s)!!.decor.getViewTreeObserver().removeOnPreDrawListener((s)!!.draw)
                    }
                }
            }
            override fun onActivityStarted(a: Activity) {

            }
            // The decor can be drawn during the return transition before resume.
            override fun onActivityStopped(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {

            }
        })
    }

    @androidx.annotation.RequiresApi(33)
    // The Story sheet has its own DecorView and stays attached below the editor.
    internal inner class State {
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
        val header: VideoDetailHeader?
        private val videoPager: Boolean

        @JvmField var originalClip: Boolean = false

        private val storyPager: View?
        private val commentInputs: CommentInputs?
        private val commentTransition = CommentDockTransition()

        constructor(activity: Activity, root: View = activity.window.decorView, pager: View? = null) {
            storyPager = pager
            this.activity = activity
            videoPager = activity.javaClass.name == UNITED_VIDEO || activity.javaClass.name == UNITED_PLAYLIST
            header = if (videoPager) VideoDetailHeader(activity, root) else null
            decor = root
            commentInputs = if (pager != null || videoPager) CommentInputs(activity, root, pager != null) else null
        }

        fun beforeDraw(): Boolean {
            if (!resumed) return true
            val now = SystemClock.uptimeMillis()
            if (header?.update(settings.get()) == false) return false
            val previous = overlay
            if (overlay == null || now - checked >= 100 ||
                (commentInputs != null && (commentInputs.current() !== bar || commentTransition.waiting))) {
                update(true)
            }
            if (((overlay != null) && (bar != null))) {
                // The overlay belongs to DecorView, outside the horizontally scrolling pager.
                // Track its source on every draw, including cancelled and reverse drags.
                if (storyPager != null) {
                    // The sheet can extend below the window. The pager starts
                    // below its header, independent of list scroll and clipping.
                    storyPager.getLocationInWindow(position)
                    val top = position[1]
                    decor.getLocationInWindow(position)
                    val surface = overlay!!.surface()
                    overlay!!.sheetOffset(storyDockOffset(top - position[1], decor.height, surface.height))
                }
                // Measure a new overlay once. Page changes reuse the existing surface.
                if (video != null && overlay !== previous && !overlay!!.surface().isLaidOut) return false
                if (videoPager && !commentTransition.waiting) {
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
            return ((((((settings.get())!!.floatingDetail(activity.javaClass.name) && !activity.isFinishing()) && !activity.isDestroyed()) && (activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT)) && !activity.isInMultiWindowMode()) && !activity.isInPictureInPictureMode())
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
                if (covered || (overlay != null && !decor.hasWindowFocus())) {
                    stopCapture()
                    overlay?.interactive(false)
                    return
                }
                val next = when {
                    commentInputs != null -> commentInputs.current()
                    activity.javaClass.name == "com.bilibili.lib.ui.GeneralActivity" ->
                        standaloneReplyInput(activity, decor) ?: findBar(activity, decor)
                    else -> findBar(activity, decor)
                }
                if (commentInputs != null && video != null) {
                    // The title and the input are mounted in separate traversals.
                    // Keep the last frame, but never send a tap to the outgoing page.
                    if (commentTransition.hold(checked, next != null, commentInputs.hasPage)) {
                        overlay?.interactive(false)
                        decor.postInvalidateOnAnimation()
                        return
                    }
                    if (next != null && next !== bar) switchCommentPage(next)
                }
                if (next !== bar) {
                    restore()
                    bar = next
                }
                if (((bar == null) || !(bar)!!.isAttachedToWindow())) {
                    return
                }
                if (overlay == null) {
                    val source = bar ?: return
                    fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
                    // An editor may itself expose a provider. Its container still owns
                    // input and emotion, even in a standalone reply Activity.
                    val comment = source.id == id("cmt3_fake_input_bar_container")
                    if (comment) {
                        if (source.findViewById<View>(id("input")) == null ||
                            source.findViewById<View>(id("emotion")) == null) return
                    } else if (!CompactDynamicDock.supports(source)) {
                        // Keep native controls intact until Compose publishes the actions.
                        return
                    }
                    originalSourceAlpha = source.alpha
                    val layer = FloatingDockOverlay(activity, decor as ViewGroup)
                    overlay = layer
                    composeSource = !comment
                    present(source)
                    val surface = if (comment) {
                        VideoCommentDock(activity, source, layer.content(), targetKey())
                            .also { video = it }.surface()
                    } else {
                        CompactDynamicDock(activity, source, layer.content())
                            .also { compact = it }.surface()
                    }
                    contentExtension = DetailContentExtension(activity, source, decor, surface, layer)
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
                if ((compact != null)) {
                    val selectedColor = FloatingBarColors.selected(activity, config, dark)
                    (compact)!!.appearance(dark, effects, selectedColor,config.s("HOME_GLASS_COLOR_MODE")=="theme")
                    (compact)!!.sync()
                } else {
                    (video)!!.appearance(dark, effects)
                }
                overlay!!.layout(safe, parameters.lift, geometry.heightDp.takeIf { it > 0f } ?: 54f)
                contentExtension!!.apply()
                compact?.sampling(true); video?.sampling(true)
                (if (compact != null) FeatureProbe.DYNAMIC else FeatureProbe.VIDEO_BOTTOM).applied()
            } catch (error: Throwable) {
                restore()
                android.util.Log.w("BiliCharm", "DETAIL_FLOATING_BYPASS", error)
                HookRuntime.log(("[BiliCharm] DETAIL_FLOATING_BYPASS " + error.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
        }

        private fun targetKey(): String {
            val opus=activity.resources.externalIdentifier("opus_nested_scroll","id",activity.packageName)
            return if(composeSource || opus!=0 && decor.findViewById<View>(opus)!=null)
                NavigationBarGeometryTargets.DYNAMIC else NavigationBarGeometryTargets.VIDEO
        }

        private fun switchCommentPage(next: ViewGroup) {
            val dock = checkNotNull(video)
            val layer = checkNotNull(overlay)
            contentExtension?.restore()
            releasePresentation()
            bar = next
            present(next)
            dock.bindCommentInput(next)
            contentExtension = DetailContentExtension(activity, next, decor, dock.surface(), layer)
        }

        private fun present(source: ViewGroup) {
            originalClip = source.clipToOutline
            originalElevation = source.elevation
            source.elevation = 0f
            source.clipToOutline = false
            presented.add(source)
        }

        private fun releasePresentation() {
            val source = bar ?: return
            presented.remove(source)
            source.clipToOutline = originalClip
            source.elevation = originalElevation
        }

        fun stopCapture() { compact?.sampling(false); video?.sampling(false) }

        fun restore() {
            visibility.reset()
            commentTransition.reset()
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
            releasePresentation()
            composeSource = false
            (overlay)!!.release()
            overlay = null
            bar = null
        }
    }

    /** The two comment pages can coexist. Resolve the foreground input before
     * drawing, even while it is still sliding into the window. */
    internal class CommentInputs(private val activity: Activity, private val root: View, private val story: Boolean) {
        private fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
        private val primaryId = id(if (story) "story_comment_container" else "pager")
        private val secondaryId = id(if (story) "story_secondary_comment_container" else "fl_tab_pager_container")
        private val commentsId = id("comment_container")
        private val titleId = id("cmt3_page_title_container")
        private val listId = id("cmt3_recycler")
        private val barId = id("cmt3_fake_input_bar_container")
        private val inputId = id("input")
        private val emotionId = id("emotion")
        private val bounds = Rect()
        private var primary: View? = null
        private var secondary: View? = null
        var hasPage = false
            private set
        var list: View? = null
            private set

        private fun container(view: View?, id: Int): View? =
            view?.takeIf { it.isAttachedToWindow && it.rootView === root } ?: root.findViewById<View>(id)

        fun current(): ViewGroup? {
            primary = container(primary, primaryId)
            secondary = container(secondary, secondaryId)
            val reply = if (story) secondary?.takeIf { it.findViewById<View>(titleId)?.isShown == true }
                else replyContainer(secondary, titleId)
            val inReply = reply != null
            val page = reply ?: if (story) primary else primary?.findViewById<View>(commentsId)
            // Follow horizontal swipes only while the main comments page intersects
            // the window. Do not hold the dock over the introduction tab.
            hasPage = page?.isShown == true && (story || inReply || page.getGlobalVisibleRect(bounds))
            if (!story && !inReply && page == null) return findBar(activity, root)
            list = if (hasPage && listId > 0) page?.findViewById(listId) else null
            if (page == null || list == null) return null
            return verifiedInput(page, barId, inputId, emotionId)
        }
    }

    companion object {
        private val presented: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

        // A standalone dynamic reply slides in as another window. Its native
        // input can already draw before the final visible bounds are available.
        private fun standaloneReplyInput(activity: Activity, root: View): ViewGroup? {
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val title = root.findViewById<View>(id("cmt3_page_title_container")) ?: return null
            val page = title.parent as? ViewGroup ?: return null
            if (!title.isShown || page.findViewById<View>(id("cmt3_recycler")) == null) return null
            return verifiedInput(page, id("cmt3_fake_input_bar_container"), id("input"), id("emotion"))
        }

        private fun verifiedInput(page: View, barId: Int, inputId: Int, emotionId: Int): ViewGroup? {
            if (barId <= 0 || inputId <= 0 || emotionId <= 0) return null
            val source = page.findViewById<View>(barId) as? ViewGroup ?: return null
            return source.takeIf { it.isShown && it.isAttachedToWindow &&
                it.findViewById<View>(inputId) != null && it.findViewById<View>(emotionId) != null }
        }

        // The player may put the reply inside the panel or add it next to
        // the panel. Never search through the background pager for a title.
        private fun replyContainer(panel: View?, titleId: Int): ViewGroup? {
            if (panel !is ViewGroup || titleId <= 0) return null
            val nested = panel.findViewById<View>(titleId)
            if (nested?.isShown == true) return nested.parent as? ViewGroup
            val parent = panel.parent as? ViewGroup ?: return null
            var match: ViewGroup? = null
            for (i in parent.indexOfChild(panel) + 1 until parent.childCount) {
                val sibling = parent.getChildAt(i) as? ViewGroup ?: continue
                if (!sibling.isShown) continue
                for (j in 0 until sibling.childCount) {
                    val child = sibling.getChildAt(j)
                    if (child.id != titleId || !child.isShown) continue
                    if (match != null) return null
                    match = sibling
                }
            }
            return match
        }

        private fun replyPage(activity: Activity, root: View): ViewGroup? {
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val panel = root.findViewById<View>(id("fl_tab_pager_container"))
            val page = replyContainer(panel, id("cmt3_page_title_container")) ?: return null
            return page.takeIf { it.getGlobalVisibleRect(Rect()) &&
                it.findViewById<View>(id("cmt3_recycler")) != null }
        }

        private fun videoInput(activity: Activity, root: View, page: ViewGroup): ViewGroup? {
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val inputId = id("cmt3_fake_input_bar_container")
            val source = verifiedInput(page, inputId, id("input"), id("emotion")) ?: return null
            return visibleBar(source, root, mutableSetOf(inputId), activity.resources.displayMetrics.density)
        }

        @JvmStatic fun findBar(activity: Activity, root: View): ViewGroup? {
            if (HostHome.matches(activity)) {
                return null
            }
            val activityName = activity.javaClass.name
            if (activityName == STORY_ACTIVITY) {
                val panel = activity.resources.externalIdentifier("story_comment", "id", activity.packageName)
                if (root.findViewById<View>(panel)?.isShown != true) return null
                return CommentInputs(activity, root, story = true).current()?.takeIf { it.getGlobalVisibleRect(Rect()) }
            }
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
