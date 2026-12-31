package com.weinaoa.bilicharm

import android.app.*
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.view.WindowCompat
import android.os.*
import android.view.*
import java.util.*
import java.util.function.Supplier
import java.lang.ref.WeakReference
import androidx.core.view.isInvisible

/**

 * Transparent status bar in the verified 8.95 video and live-room windows.

 */
class ImmersiveStatusBarHook {
    private lateinit var settings: Supplier<Config>

    private val activities: MutableMap<Activity, State> = WeakHashMap()

    private val decors: MutableMap<View, State> = WeakHashMap()

    private val windows: MutableMap<Window, State> = WeakHashMap()

    private val controllers: MutableMap<WindowInsetsController, State> = WeakHashMap()
    private val requestedDecorFits = WeakHashMap<Window, Boolean>()
    private lateinit var storyInsets: StoryStatusInsets

    constructor(settings: Supplier<Config>) {
        this.settings = settings
        storyInsets = StoryStatusInsets(settings)
    }

    @Throws(Exception::class)
    internal fun install(application: Application, dex: HostDex) {
        PlayerSpeedTipLayout.install(dex) { settings.get().b("IMMERSIVE_STATUS_BAR") }
        storyInsets.install(dex)
        runCatching {
            val trigger = dex.method("video collapsing toolbar scrim trigger") {
                matcher {
                    declaredClass("com.google.android.material.appbar.CollapsingToolbarLayout")
                    name("getScrimVisibleHeightTrigger")
                    paramCount(0)
                    returnType("int")
                }
            }.getMethodInstance(dex.loader)
            HookRuntime.hookMethod(trigger, object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    val layout = p.thisObject as? ViewGroup ?: return
                    val state = decors[layout.rootView] ?: return
                    if (state.scrimLayout !== layout || p.hasThrowable()) return
                    val native = p.result as? Int ?: return
                    val adjusted = videoScrimTrigger(native, state.scrimInset, layout.height)
                    if (adjusted != native) p.setResult(adjusted)
                }
            })
        }.onFailure { HookRuntime.log("VIDEO_SCRIM_TRIGGER_UNAVAILABLE: $it") }
        val livePage = runCatching { LiveRoomStatusLayout.resolve(dex) }
            .onFailure { HookRuntime.log("LIVE_STATUS_LAYOUT_UNAVAILABLE: $it") }.getOrNull()
        val chronos = livePage?.let {
            runCatching { LiveRoomChronosLayout.install(dex) }
                .onFailure { HookRuntime.log("LIVE_STATUS_CHRONOS_UNAVAILABLE: $it") }.getOrNull()
        }
        if (livePage != null) {
            runCatching { LiveRoomChronosLayout.installSurfaceHook(chronos) }
                .onFailure { HookRuntime.log("LIVE_STATUS_SURFACE_UNAVAILABLE: $it") }
        }
        val wallpaper = livePage?.let {
            runCatching { LiveRoomWallpaper.install(dex) }
                .onFailure { HookRuntime.log("LIVE_STATUS_WALLPAPER_UNAVAILABLE: $it") }.getOrNull()
        }
        Reflector.findAndHookMethod(View::class.java, "dispatchApplyWindowInsets", WindowInsets::class.java, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val destination = p.thisObject as View
                val status = decors[destination.rootView] ?: return
                val input = p.args.first() as WindowInsets
                status.insetsFor(destination, input)?.let { contentInsets -> p.args[0] = contentInsets }
            }
        })
        Reflector.findAndHookMethod(View::class.java, "setSystemUiVisibility", Int::class.javaPrimitiveType!!, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val owner = decors[p.thisObject] ?: return
                val requested = p.args[0] as Int
                p.args[0] = owner.hostSystemUi(requested)
            }
        })
        Reflector.findAndHookMethod(phoneWindowImplementation(), "setStatusBarColor", Int::class.javaPrimitiveType!!, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val owner = windows[p.thisObject] ?: return
                p.args[0] = owner.hostStatusColor(p.args[0] as Int)
            }
        })
        if ((Build.VERSION.SDK_INT >= 30)) {
            val decorFit = Window::class.java.getMethod("setDecorFitsSystemWindows", Boolean::class.javaPrimitiveType)
            HookRuntime.hookMethod(decorFit, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val target = p.thisObject as Window
                    val owner = windows[target]
                    if (owner?.changing == true) return
                    requestedDecorFits[target] = p.args[0] == true
                    if (owner != null && owner.live && owner.applied && owner.eligible()) {
                        p.args[0] = false
                    }
                }
            })
            Reflector.findAndHookMethod(insetsControllerImplementation(), "setSystemBarsAppearance", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    controllers[p.thisObject]?.hostIconAppearance(p.args[0] as Int, p.args[1] as Int)
                }
            })
        }
        StartupActivities.attach(application, object : HookActivityLifecycle() {
            override fun onActivityCreated(a: Activity, b: Bundle?) {
                val live = a.javaClass.isLiveRoomActivity()
                if (!live && a.javaClass.name != STORY_ACTIVITY && a.javaClass.name !in videoDetailActivities) return
                val status = State(a, live, livePage, chronos, wallpaper)
                activities[a] = status
                decors[status.decor] = status
                windows[status.window] = status
                status.watch()
            }

            override fun onActivityStarted(a: Activity) { activities[a]?.takeIf { it.followsVisibility }?.activate() }
            override fun onActivityStopped(a: Activity) { activities[a]?.takeIf { it.followsVisibility }?.stop() }
            override fun onActivityResumed(a: Activity) { activities[a]?.activate() }
            override fun onActivityPaused(a: Activity) { activities[a]?.takeUnless { it.followsVisibility }?.deactivate() }

            override fun onActivityDestroyed(a: Activity) {
                val status = activities.remove(a) ?: return
                decors.remove(status.decor)
                windows.remove(status.window)
                controllers.values.removeIf { it === status }
                status.close()
            }
        })
        HookRuntime.log("[BiliCharm] IMMERSIVE_STATUS_READY 8.95 video and live")
    }

    private inner class State(
        private val activity: Activity,
        val live: Boolean,
        livePage: Class<out android.widget.FrameLayout>?,
        chronos: LiveRoomChronosLayout?,
        wallpaper: LiveRoomWallpaper?,
    ) {
        val window: Window = activity.window
        val decor: View = window.decorView
        private val videoDetails = activity.javaClass.name in videoDetailActivities
        val followsVisibility = live || videoDetails
        private val liveLayout = if (live) livePage?.let { LiveRoomStatusLayout(decor, it, chronos, wallpaper) } else null
        private val handler = Handler(Looper.getMainLooper())
        private var active = false
        var changing = false
            private set
        val applied get() = savedWindow != null
        // A finishing video window can still be drawn during the exit transition.
        private val keepExitAppearance get() = videoDetails && activity.isFinishing && applied
        private var savedWindow: StatusWindowSnapshot? = null
        private var observer: ViewTreeObserver? = null

        private var safeTop = 0
        private val location = IntArray(2)
        private val liveRoomPadding = LiveBottomPadding()
        private var hiddenGradient: View? = null
        private val liveRoomId = id("room_root_layout")
        private val protection by lazy { StatusBarProtection(window) }

        private val topMenuId = id("nav_top_bar")
        private val collapsingId = id("collapsing_toolbar")
        var scrimLayout: ViewGroup? = null
            private set
        var scrimInset = 0
            private set
        private val liveHeaderId = id("native_top_container")


        @JvmField val menus: MutableMap<View, MenuInset> = WeakHashMap()

        private val frame = ViewTreeObserver.OnPreDrawListener {
            update()
            val movedControls = adjustMenu()
            PlaybackDiagnostics.allowFrame(activity, movedControls)
        }

        private val tick = object : Runnable {
            override fun run() {
                if (!active) return
                update()
                if (active) handler.postDelayed(this, 1000L)
            }
        }

        fun watch() {
            observer = decor.viewTreeObserver.also { it.addOnPreDrawListener(frame) }
        }

        fun activate() {
            active = true
            update()
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 1000L)
        }

        fun stop() {
            if (active && live && activity.retainLiveLayoutOnStop()) {
                handler.removeCallbacks(tick)
                return
            }
            deactivate()
        }

        fun deactivate() {
            active = false
            handler.removeCallbacks(tick)
            if (!applied) liveLayout?.restore()
            if (!keepExitAppearance) restore()
        }

        fun close() {
            val attached = decor.viewTreeObserver
            if (attached.isAlive) attached.removeOnPreDrawListener(frame)
            observer?.takeIf { it !== attached && it.isAlive }?.removeOnPreDrawListener(frame)
            observer = null
            deactivate()
        }

        private fun id(name: String): Int {
            return activity.getResources().externalIdentifier(name, "id", activity.getPackageName())
        }

        fun eligible(): Boolean {
            if (keepExitAppearance) return true
            if (!active) return false
            if (live && activity.isFinishing && applied) return true
            if (!activity.acceptsPortraitInsets()) return false
            if (live && liveLayout?.available() != true) return false
            return settings.get().b("IMMERSIVE_STATUS_BAR") &&
                window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0
        }

        fun insetsFor(destination: View, raw: WindowInsets): WindowInsets? {
            if (destination !== decor && destination.id != android.R.id.content) return null
            if (!eligible()) return null
            // AndroidX observes the unmodified window. Only the activity's content draws across it.
            return if (destination === decor) null else NativeInsetProjection.Status.omitFromContent(raw)
        }

        fun hostSystemUi(requested: Int): Int {
            val saved = savedWindow ?: return requested
            if (changing) return requested
            saved.legacyLightIcons = requested and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0
            return if (eligible() && needsLegacyStatusFlags()) requested or STATUS_LAYOUT else requested
        }

        fun hostStatusColor(requested: Int): Int {
            val saved = savedWindow ?: return requested
            if (changing) return requested
            saved.color = requested
            return if (eligible()) Color.TRANSPARENT else requested
        }

        @androidx.annotation.RequiresApi(30)
        fun hostIconAppearance(requested: Int, mask: Int) {
            if (!changing && mask and LIGHT_STATUS_ICONS != 0) {
                savedWindow?.modern?.lightIcons = requested and LIGHT_STATUS_ICONS != 0
            }
        }

        fun update() {
            if (changing) {
                return
            }
            try {
                if (!eligible()) {
                    restore()
                    return
                }
                changing = true
                val config = settings.get()
                val nativeLiveNavigation = live && !config.b("NAVIGATION_EDGE_TO_EDGE")
                val saved = savedWindow ?: StatusWindowSnapshot(window, requestedDecorFits[window] != false).also {
                    savedWindow = it
                    startLiveWindowLayout(it.navigationColor, nativeLiveNavigation)
                    decor.requestApplyInsets()
                }
                if (needsLegacyStatusFlags()) {
                    val currentUi = decor.systemUiVisibility
                    val fullscreen = currentUi or STATUS_LAYOUT
                    if (currentUi != fullscreen) decor.systemUiVisibility = fullscreen
                }
                var flags: Int = window.getAttributes().flags
                if ((((flags and FLAGS_MASK)) != WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS, FLAGS_MASK)
                }
                if ((window.getStatusBarColor() != Color.TRANSPARENT)) {
                    window.setStatusBarColor(Color.TRANSPARENT)
                }
                if (((Build.VERSION.SDK_INT >= 29) && window.isStatusBarContrastEnforced())) {
                    window.setStatusBarContrastEnforced(false)
                }
                if ((Build.VERSION.SDK_INT >= 30)) {
                    saved.modern?.extend(window, nativeLiveNavigation)
                    window.insetsController?.let { controllers[it] = this }
                }
                storyInsets.statusReady(activity)
                val navFill = saved.navigationColor.takeIf { nativeLiveNavigation && Build.VERSION.SDK_INT >= 30 }
                protection.apply(config.b("STATUS_BAR_PROTECTION"), navFill)
                FeatureProbe.STATUS.applied()
                if (!decor.isLaidOut()) {
                    decor.requestApplyInsets()
                }
            } catch (e: Throwable) {
                changing = false
                restore()
                FeatureProbe.STATUS.failed("布局失败")
                HookRuntime.log(("[BiliCharm] IMMERSIVE_STATUS_BYPASS " + e.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
        }

        private fun needsLegacyStatusFlags() = !live || Build.VERSION.SDK_INT < 30

        private fun startLiveWindowLayout(navigationColor: Int, nativeNavigation: Boolean) {
            if (!live || Build.VERSION.SDK_INT < 30) return
            if (Build.VERSION.SDK_INT < 35) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                return
            }
            val navContrast = window.isNavigationBarContrastEnforced
            WindowCompat.enableEdgeToEdge(window)
            if (nativeNavigation) {
                window.navigationBarColor = navigationColor
                window.isNavigationBarContrastEnforced = navContrast
            }
        }

        fun adjustMenu(): Boolean {
            if (live && !applied && liveLayout != null) {
                val config = settings.get()
                if (active && activity.acceptsPortraitInsets() && config.b("NAVIGATION_EDGE_TO_EDGE") &&
                    !config.b("IMMERSIVE_STATUS_BAR") &&
                    window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0
                ) {
                    val raw = decor.rootWindowInsets ?: return false
                    return liveLayout.place(0, navigationHeight(raw))
                }
                liveLayout.restore()
                return false
            }
            if (!applied || !eligible()) return false
            val insets = decor.rootWindowInsets ?: return false
            safeTop = window.fullWidthSafeTop(insets)
            if (live) return adjustRoomControls()
            val toolbar = find(topMenuId) ?: return false
            if (toolbar.javaClass.name != "com.bilibili.ship.theseus.united.widget.TouchAwareToolbar") return false
            return offsetMenu(toolbar)
        }

        private fun adjustRoomControls(): Boolean {
            val header = find(liveHeaderId) as? ViewGroup
            val headerReady = header != null && header.height > 0
            val shade = header?.takeIf { headerReady }?.getChildAt(0)?.takeIf {
                it.javaClass == View::class.java && it.background is GradientDrawable
            }
            if (shade !== hiddenGradient) {
                restoreRoomGradient()
                if (shade?.visibility == View.VISIBLE) {
                    shade.visibility = View.INVISIBLE
                    hiddenGradient = shade
                }
            } else if (shade?.visibility == View.VISIBLE) {
                shade.visibility = View.INVISIBLE
            }

            val raw = decor.rootWindowInsets ?: return false
            val changedPage = liveLayout?.place(safeTop, navigationHeight(raw)) == true
            val changedRoom = liveRoomPadding.place(find(liveRoomId), nativeNavInset())
            return changedPage || changedRoom
        }

        private fun navigationHeight(raw: WindowInsets) = if (Build.VERSION.SDK_INT >= 30) {
            raw.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else {
            raw.stableInsetBottom
        }

        private fun nativeNavInset(): Int {
            if (settings.get().b("NAVIGATION_EDGE_TO_EDGE")) return 0
            val insets = decor.rootWindowInsets ?: return 0
            if (Build.VERSION.SDK_INT < 30) return insets.systemWindowInsetBottom
            return insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        }

        private fun find(id: Int): View? = if (id == 0) null else decor.findViewById(id)

        private fun restoreRoomGradient() {
            hiddenGradient?.let { if (it.isInvisible) it.isInvisible = false }
            hiddenGradient = null
        }

        private fun remainingTop(container: View?, padding: Int = 0): Int {
            if (container == null) return 0
            container.getLocationInWindow(location)
            return remainingTopInset(safeTop, location[1] + padding)
        }

        private fun offsetMenu(menu: View?): Boolean {
            if (menu == null || menu.height <= 0) return false
            val parent = menu.parent as? ViewGroup ?: return false
            val params = menu.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
            val saved = menus.getOrPut(menu) { MenuInset(params.topMargin) }
            if (params.topMargin != saved.applied) saved.original = params.topMargin
            saved.applied = saved.original + remainingTop(parent, parent.paddingTop)
            if (videoDetails && collapsingId > 0 && parent.id == collapsingId) {
                scrimLayout = parent
                scrimInset = saved.applied - saved.original
            }
            if (params.topMargin == saved.applied) return false
            params.topMargin = saved.applied
            menu.layoutParams = params
            return true
        }

        fun restoreMenus() {
            scrimLayout = null
            scrimInset = 0
            liveRoomPadding.release()
            liveLayout?.restore()
            restoreRoomGradient()
            for (entry in menus.entries) {

                var menu: View = entry.key
                var saved: MenuInset = entry.value
                val p = (menu)!!.getLayoutParams() as? ViewGroup.MarginLayoutParams
                if ((p != null && ((p)!!.topMargin == (saved)!!.applied))) {
                    (p)!!.topMargin = (saved)!!.original
                    (menu)!!.setLayoutParams(p)
                }
            }
            menus.clear()
        }

        private fun restore() {
            if (changing) return
            val saved = savedWindow ?: return
            savedWindow = null
            changing = true
            try {
                try {
                    protection.restore()
                    restoreMenus()
                } finally {
                    saved.restore(window, live)
                    decor.requestApplyInsets()
                }
            } catch (e: Throwable) {
                HookRuntime.log(("[BiliCharm] IMMERSIVE_STATUS_RESTORE " + e.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
        }
    }

    private class StatusWindowSnapshot(window: Window, private val decorFits: Boolean) {
        var color: Int = window.statusBarColor
        val navigationColor: Int = window.navigationBarColor
        private val flags = window.attributes.flags
        private val layout = window.decorView.systemUiVisibility and STATUS_LAYOUT
        var legacyLightIcons = window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0
        private val contrast = Build.VERSION.SDK_INT >= 29 && window.isStatusBarContrastEnforced
        val modern = if (Build.VERSION.SDK_INT >= 30) StatusInsetsLayout(window) else null

        fun restore(window: Window, live: Boolean) {
            if (live && Build.VERSION.SDK_INT >= 30) WindowCompat.setDecorFitsSystemWindows(window, decorFits)
            window.statusBarColor = color
            window.setFlags(flags, FLAGS_MASK)
            val decor = window.decorView
            val icons = if (legacyLightIcons) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
            decor.systemUiVisibility = (decor.systemUiVisibility and UI_MASK.inv()) or layout or icons
            if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = contrast
            if (Build.VERSION.SDK_INT >= 30) modern?.restore(window)
        }
    }

    @androidx.annotation.RequiresApi(30)
    internal class StatusInsetsLayout(window: Window) {
        private val status = WindowInsets.Type.statusBars()
        private val navigation = WindowInsets.Type.navigationBars()
        private val nativeFit = window.attributes.fitInsetsTypes
        private val nativeCutout = window.attributes.layoutInDisplayCutoutMode
        var lightIcons = (window.insetsController?.systemBarsAppearance ?: 0) and LIGHT_STATUS_ICONS != 0

        fun extend(window: Window, nativeNavigation: Boolean) {
            val managed = if (nativeNavigation) status or navigation else status
            val retained = if (nativeNavigation) nativeFit and navigation else 0
            write(window, managed, retained, WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS)
        }

        fun restore(window: Window) {
            write(window, status, nativeFit and status, nativeCutout)
            val appearance = if (lightIcons) LIGHT_STATUS_ICONS else 0
            window.insetsController?.setSystemBarsAppearance(appearance, LIGHT_STATUS_ICONS)
        }

        private fun write(window: Window, managed: Int, retained: Int, cutout: Int) {
            val layout = window.attributes
            val fit = (layout.fitInsetsTypes and managed.inv()) or retained
            if (layout.fitInsetsTypes == fit && layout.layoutInDisplayCutoutMode == cutout) return
            layout.fitInsetsTypes = fit
            layout.layoutInDisplayCutoutMode = cutout
            window.attributes = layout
        }
    }

    /** Tracks the room bottom padding across host relayouts. */
    private class LiveBottomPadding {
        private var view: View? = null
        private var native = 0
        private var last: Int? = null

        fun place(target: View?, inset: Int): Boolean {
            val released = if (target !== view) release() else false
            if (target == null) return released
            val current = edge(target)
            if (last != current) native = current
            view = target
            val next = maxOf(native, inset)
            last = next
            if (current == next) return released
            write(target, next)
            return true
        }

        fun release(): Boolean {
            val target = view ?: return false
            val written = last
            view = null
            last = null
            if (edge(target) != written || written == native) return false
            write(target, native)
            return true
        }

        private fun edge(target: View): Int = target.paddingBottom

        private fun write(target: View, value: Int) {
            target.setPadding(target.paddingLeft, target.paddingTop, target.paddingRight, value)
        }
    }

    private class MenuInset(var original: Int) {
        var applied = original
    }

    companion object {
        private val videoDetailActivities = setOf(UNITED_VIDEO, UNITED_PLAYLIST)
        @androidx.annotation.RequiresApi(30)
        private const val LIGHT_STATUS_ICONS = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        private val STATUS_LAYOUT = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        private val UI_MASK = STATUS_LAYOUT or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        private val FLAGS_MASK: Int = (WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    }
}
