/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.*
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.*
import android.util.TypedValue
import android.view.*
import androidx.core.graphics.drawable.toDrawable
import java.lang.reflect.Field
import java.util.*
import java.util.function.Supplier

/** Coordinates navigation insets and the separate windows used by video editors. */
internal class NavigationBarHook(
    private val settings: Supplier<Config>,
    private val composeDockOwnsInsets: (Activity) -> Boolean,
    private val detailGlass: DetailFloatingBarHook?,
    private val detailScroll: DetailBottomBarHook,
) {

    private val activities: MutableMap<Activity, State> = WeakHashMap()
    private val dialogs: MutableMap<Dialog, State> = WeakHashMap()

    private val decors: MutableMap<View, State> = WeakHashMap()

    private val windows: MutableMap<Window, State> = WeakHashMap()

    private val controllers: MutableMap<WindowInsetsController, State> = WeakHashMap()
    private val main = Handler(Looper.getMainLooper())
    private var sharePanel: Field? = null

    @Throws(Exception::class)
    fun install(application: Application, dex: HostDex) {
        NavigationTouchSafety.install()
        runCatching { StoryMediaNavigation.install(dex) { activities[it]?.eligible() == true } }
            .onFailure { HookRuntime.log("STORY_NAV_MEDIA_UNAVAILABLE: $it") }
        sharePanel = runCatching { findSharePanel(dex) }
            .onFailure { HookRuntime.log("SHARE_NAV_PANEL_UNSUPPORTED: $it") }.getOrNull()
        val dialogType = Dialog::class.java
        HookRuntime.hookMethod(dialogType.getMethod("show"), object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!param.hasThrowable()) adoptDialog(param.thisObject as Dialog)
            }
        })
        Reflector.findAndHookMethod(Dialog::class.java, "dismiss", object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val dialog = p.thisObject as Dialog
                if (Looper.myLooper() == Looper.getMainLooper()) removeDialog(dialog)
                else main.post { removeDialog(dialog) }
            }
        })
        Reflector.findAndHookMethod(View::class.java, "dispatchApplyWindowInsets", WindowInsets::class.java, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val owner = decors[p.thisObject] ?: return
                val windowInsets = p.args.first() as WindowInsets
                owner.insetsForDispatch(windowInsets)?.let { edited -> p.args[0] = edited }
            }
        })
        var phoneWindow: Class<*> = phoneWindowImplementation()
        Reflector.findAndHookMethod(phoneWindow, "setNavigationBarColor", Int::class.javaPrimitiveType!!, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                var s: State? = windows.get(p.thisObject)
                if ((((s != null) && (s)!!.applied) && !(s)!!.changing)) {
                    (s)!!.originalColor = (p.args[0] as Int)
                    if ((s)!!.eligible()) {
                        p.args[0] = Color.TRANSPARENT
                    }
                }
            }
        })
        if ((Build.VERSION.SDK_INT >= 28)) {
            Reflector.findAndHookMethod(phoneWindow, "setNavigationBarDividerColor", Int::class.javaPrimitiveType!!, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    var s: State? = windows.get(p.thisObject)
                    if ((((s != null) && (s)!!.applied) && !(s)!!.changing)) {
                        (s)!!.originalDivider = (p.args[0] as Int)
                        if ((s)!!.eligible()) {
                            p.args[0] = Color.TRANSPARENT
                        }
                    }
                }
            })
        }
        Reflector.findAndHookMethod(View::class.java, "setSystemUiVisibility", Int::class.javaPrimitiveType!!, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                var s: State? = decors.get(p.thisObject)
                if ((((s == null) || !(s)!!.applied) || (s)!!.changing)) {
                    return
                }
                var requested: Int = (p.args[0] as Int)
                (s)!!.originalUi = ((((s)!!.originalUi and (View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv())) or ((requested and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)))
                if ((s)!!.eligible()) {
                    p.args[0] = (s)!!.navigationUi(requested)
                }
            }
        })
        if ((Build.VERSION.SDK_INT >= 30)) {
            Reflector.findAndHookMethod(insetsControllerImplementation(), "setSystemBarsAppearance", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    var s: State? = controllers.get(p.thisObject)
                    if ((((s == null) || !(s)!!.applied) || (s)!!.changing)) {
                        return
                    }
                    var mask: Int = (p.args[1] as Int)
                    var requested: Int = (p.args[0] as Int)
                    if ((((mask and WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)) == 0)) {
                        return
                    }
                    (s)!!.originalAppearance = ((((s)!!.originalAppearance and (mask).inv())) or ((requested and mask)))
                    if (s.keepKeyboardAppearance) return
                    if ((s)!!.eligible()) {
                        p.args[0] = (((requested and (WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS).inv())) or ((if ((s)!!.lightBackground()) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0)))
                    }
                }
            })
        }
        StartupActivities.attach(application, object : HookActivityLifecycle() {
            private fun prepare(a: Activity) {
                activities.getOrPut(a) { State(a).also(::watchWindow) }.show()
            }

            override fun onActivityPreCreated(a: Activity, b: Bundle?) = prepare(a)
            override fun onActivityCreated(a: Activity, b: Bundle?) = prepare(a)
            override fun onActivityResumed(a: Activity) {
                activities[a]?.setPolling(true)
            }

            override fun onActivityPaused(a: Activity) {
                activities[a]?.setPolling(false)
            }

            override fun onActivityDestroyed(a: Activity) {
                val owned = dialogs.filterValues { it.activity === a }.keys
                owned.forEach(::removeDialog)
                activities.remove(a)?.let(::retireWindow)
            }

            override fun onActivityStarted(a: Activity) {
                activities[a]?.show()
                for ((dialog, state) in dialogs) {
                    if (state.activity === a && dialog.isShowing) state.show(poll = true)
                }
            }

            override fun onActivityStopped(a: Activity) {
                for (state in dialogs.values.toList()) {
                    if (state.activity === a) state.hide()
                }
                activities[a]?.let { state ->
                    if (state.applied && a.retainLiveLayoutOnStop()) state.setPolling(false)
                    else state.hide()
                }
            }
        })
        HookRuntime.log("[BiliCharm] NAVIGATION_EDGE_READY bottom insets preserved")
    }

    private fun adoptDialog(dialog: Dialog) {
        if (dialogs.containsKey(dialog)) return
        val targetWindow = dialog.window ?: return
        val activity = dialog.ownerActivity ?: dialog.context.activityOwner()
            ?: activities.keys.filter { activities[it]?.resumed == true }.singleOrNull() ?: return
        val root = targetWindow.decorView
        val panel = findDialogPanel(dialog, root, activity)
        val layout = panel ?: root.findViewById<View>(android.R.id.content) as? ViewGroup ?: return
        val messageDialog = panel == null && activities[activity]?.messageInsets == MessageNavigationInsets.Compose
        val navigation = State(activity, targetWindow, layout, requireBottom = panel == null, messageDialog = messageDialog)
        dialogs[dialog] = navigation
        watchWindow(navigation)
        navigation.show(poll = true)
    }

    private fun findDialogPanel(dialog: Dialog, root: View, owner: Activity): ViewGroup? {
        val sheetId = owner.resources.externalIdentifier("design_bottom_sheet", "id", owner.packageName)
        val materialSheet = if (sheetId > 0) root.findViewById<View>(sheetId) as? ViewGroup else null
        if (materialSheet != null) return materialSheet
        val field = sharePanel?.takeIf { it.declaringClass.isInstance(dialog) } ?: return null
        return runCatching {
            (field.get(dialog) as? ViewGroup)?.takeIf { it.rootView === root }
        }.getOrNull()
    }

    private fun findSharePanel(dex: HostDex): Field? {
        val sharePackage = "kntr.common.share.api"
        val callback = dex.optionalMethod("share panel dismiss callback") {
            searchPackages(sharePackage)
            matcher {
                returnType("void")
                usingStrings("KShare", "SharePanelDialog: failed to run action after the panel was hidden")
            }
        }
        if (callback == null) {
            HookRuntime.log("SHARE_NAV_PANEL_NOT_APPLICABLE")
            return null
        }
        val setup = dex.method("share panel dialog layout") {
            matcher {
                declaredClass(callback.className); name("onCreate"); paramTypes("android.os.Bundle")
                returnType("void")
                addInvoke {
                    declaredClass("com.google.android.material.bottomsheet.BottomSheetBehavior")
                    name("from"); paramTypes(View::class.java)
                }
            }
        }
        check(Dialog::class.java.isAssignableFrom(setup.getClassInstance(dex.loader)))
        val callbackFields = callback.usingFields.map { it.field.descriptor }.toSet()
        val field = setup.usingFields.asSequence()
            .filter { it.usingType.isRead() && it.field.className == setup.className }
            .map { it.field }.distinctBy { it.descriptor }
            .filter { it.typeName.startsWith("$sharePackage.") && it.descriptor in callbackFields }
            .map { it.getFieldInstance(dex.loader) }
            .single { ViewGroup::class.java.isAssignableFrom(it.type) }
            .apply { isAccessible = true }
        HookRuntime.log("SHARE_NAV_PANEL_READY")
        return field
    }

    private fun removeDialog(dialog: Dialog) {
        dialogs.remove(dialog)?.let(::retireWindow)
    }

    private fun watchWindow(state: State) {
        decors[state.decor] = state
        windows[state.window] = state
        state.watch()
    }

    private fun retireWindow(state: State) {
        decors.remove(state.decor)
        windows.remove(state.window)
        controllers.values.removeIf { it === state }
        state.close()
    }

    private inner class State {
        lateinit var activity: Activity

        lateinit var window: Window

        lateinit var decor: View

        private val handler = Handler(Looper.getMainLooper())
        private var observer: ViewTreeObserver? = null

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            val changed = update()
            if (storySheet && visibility.started) detailScroll.updateStory(decor)
            val ready = Build.VERSION.SDK_INT < 33 || !visibility.started || storyDock?.beforeDraw() != false
            if (!ready) false
            else if (!changed) true
            else !dialogWindow && PlaybackDiagnostics.allowFrame(activity, changed = true)
        }

        private val tick = object : Runnable {
            override fun run() {
                if (!resumed) return
                update()
                if (resumed) {
                    handler.postDelayed(this, 500)
                }
            }
        }

        @JvmField var content: View? = null

        lateinit var mainInsets: MainNavigationInsets
        private lateinit var composeHomeInsets: ComposeHomeNavigation

        lateinit var settingsInsets: SettingsNavigationInsets

        lateinit var detailInsets: DetailNavigationInsets

        @JvmField val pageInsets: PageNavigationInsets = PageNavigationInsets()
        private val pagerInsets = PagerNavigationInsets()
        private val webInsets: WebNavigationInsets?
        private val storyInsets: StoryNavigationInsets?

        private val visibility = NavigationVisibility()
        private val keepExitAppearance get() = visibility.keepVideoExit(
            applied, detailInsets.videoSurface(), dialogWindow, activity.isFinishing
        )
        val messageInsets: MessageNavigationInsets?
        private val messageTouch = NavigationTouchSafety.Reservation()
        private var sheetInsets: BottomSheetNavigationInsets? = null
        private var editorStrip: ColorDrawable? = null
        private var sheetStrip: ColorDrawable? = null
        private val releaseSheetStrip = Runnable {
            if (!imeVisible && decor.hasWindowFocus()) clearSheetStrip()
        }
        private val editorLocation by lazy { IntArray(2) }
        private var storyEditorSheet: State? = null
        private var storySheet = false
        private var storyDock: DetailFloatingBarHook.State? = null
        private var dialogWindow = false
        private var requireBottomWindow = false
        private var videoEditor = false
        private var editorStatus: VideoEditorStatus? = null
        private val messageDialog: Boolean
        private val opusDetailDialog: Boolean
        private var keyboard: NavigationImeMotion? = null
        private var replyEditorId = View.NO_ID
        private var homeCategory = false
        private val statusPadding = NativeStatusPadding()
        val isKeyboardAnimating get() = Build.VERSION.SDK_INT >= 30 && keyboard?.inProgress == true
        val keepKeyboardInsets get() = keyboard != null && (isKeyboardAnimating || imeVisible)
        val keepKeyboardAppearance get() = keepKeyboardInsets || (hostOwnsMessageInsets && imeVisible)
        private val hostOwnsMessageInsets get() = messageInsets == MessageNavigationInsets.Compose

        var resumed = false
            private set
        @JvmField var changing: Boolean = false
        @JvmField var applied: Boolean = false
        @JvmField var contrast: Boolean = false
        @JvmField var imeVisible: Boolean = false
        @JvmField var failed: Boolean = false

        @JvmField var bottomInset: Int = 0
        @JvmField var statusInset: Int = 0
        @JvmField var originalColor: Int = 0
        @JvmField var originalDivider: Int = 0
        @JvmField var originalUi: Int = 0
        @JvmField var originalFlags: Int = 0
        @JvmField var originalFitTypes: Int = 0
        @JvmField var originalAppearance: Int = 0

        constructor(a: Activity, target: Window = a.window, sheet: ViewGroup? = null, requireBottom: Boolean = false,
                    messageDialog: Boolean = false) {
            activity = a
            window = target
            decor = window.getDecorView()
            dialogWindow = sheet != null
            if (sheet != null && !requireBottom && a.javaClass.name == STORY_ACTIVITY) {
                val pagerId = a.resources.externalIdentifier("story_bottom_pager", "id", a.packageName)
                val pager = if (pagerId > 0) sheet.findViewById<View>(pagerId) else null
                storySheet = pager != null
                if (pager != null && Build.VERSION.SDK_INT >= 33 && settings.get()?.b("VIDEO_GLASS_BOTTOM_BAR") == true) {
                    storyDock = detailGlass?.State(a, decor, pager)?.apply { resumed = true }
                }
            }
            if (requireBottom && a.javaClass.name == STORY_ACTIVITY) {
                storyEditorSheet = dialogs.values.singleOrNull {
                    it.activity === a && it.storySheet && it.decor.isShown && it.applied
                }
            }
            requireBottomWindow = requireBottom
            this.messageDialog = messageDialog
            opusDetailDialog = requireBottom && a.javaClass.name == COMPOSE_VERTEX && a.isOpusDetail()
            messageInsets = if (dialogWindow) null else MessageNavigationInsets.forActivity(a)
            if (!dialogWindow && a.javaClass.name == "com.bilibili.lib.ui.GeneralActivity") {
                replyEditorId = a.resources.externalIdentifier("fake_input_layout", "id", a.packageName)
                val args = a.intent?.getBundleExtra("fragment_args")
                homeCategory = isHomeCategoryRoute(args?.getString("blrouter.pureurl"))
            }
            sheetInsets = sheet?.let {
                BottomSheetNavigationInsets(it, !requireBottom && !storySheet && a.javaClass.name == STORY_ACTIVITY)
            }
            mainInsets = MainNavigationInsets(a)
            composeHomeInsets = ComposeHomeNavigation(a)
            settingsInsets = SettingsNavigationInsets(a)
            detailInsets = DetailNavigationInsets(a, settings)
            webInsets = if (dialogWindow) null else WebNavigationInsets.forActivity(a)
            storyInsets = if (!dialogWindow && a.javaClass.name == STORY_ACTIVITY) StoryNavigationInsets(a) else null
            val root = decor as? ViewGroup
            if (Build.VERSION.SDK_INT >= 30 && root != null && supportsContinuousKeyboard(a)) {
                keyboard = NavigationImeMotion.attach(root) {
                    if (visibility.started) {
                        update()
                        decor.requestApplyInsets()
                    }
                }
            }
        }

        fun watch() {
            observer = decor.viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
        }

        fun show(poll: Boolean = false) {
            visibility.started = true
            if (storySheet) detailScroll.attachStory(activity, decor)
            update()
            if (poll) setPolling(true)
        }

        fun setPolling(active: Boolean) {
            resumed = active
            handler.removeCallbacks(tick)
            if (active) handler.post(tick)
        }

        fun hide() {
            setPolling(false)
            visibility.started = false
            if (storySheet) detailScroll.detachStory(decor)
            if (Build.VERSION.SDK_INT >= 33) storyDock?.restore()
            if (!keepExitAppearance) restore()
            restoreEditorStatus()
        }

        fun close() {
            val registered = observer
            observer = null
            val current = decor.viewTreeObserver
            if (current.isAlive) current.removeOnPreDrawListener(preDraw)
            if (registered !== current && registered?.isAlive == true) registered.removeOnPreDrawListener(preDraw)
            try {
                hide()
            } finally {
                if (Build.VERSION.SDK_INT >= 30) keyboard?.close()
                keyboard = null
            }
        }

        fun insetsForDispatch(insets: WindowInsets): WindowInsets? {
            captureInsets(insets)
            val contentOwnsBottom = applied && eligible()
            if (Build.VERSION.SDK_INT >= 30 && requireBottomWindow && imeVisible && isComposeResizeDialog()) {
                val ime = WindowInsets.Type.ime()
                val pageIme = activity.window.decorView.rootWindowInsets?.getInsets(ime)?.bottom
                CompatibilityDiagnostics.record("NAVIGATION_OPUS_EDITOR_IME dock=${hasComposeCommentDock()} " +
                    "opus=$opusDetailDialog applied=$applied " +
                    "height=${decor.height} pageIme=$pageIme dialogIme=${insets.getInsets(ime).bottom}")
            }
            // The Story sheet never owns the editor's IME. Passing navigation
            // insets back to it during dismissal briefly exposes the black player.
            val editorOwnsBottom = !storySheet && (imeVisible || isKeyboardAnimating)
            if (!contentOwnsBottom || editorOwnsBottom || hostOwnsMessageInsets) return null
            return NativeInsetProjection.Navigation.omitFromContent(insets)
        }

        private fun captureInsets(insets: WindowInsets) {
            if ((Build.VERSION.SDK_INT >= 30)) {
                bottomInset = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                if (insets.isVisible(WindowInsets.Type.navigationBars())) {
                    bottomInset = maxOf(bottomInset, insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
                }
            } else {
                bottomInset = insets.getStableInsetBottom()
            }
            statusInset = window.fullWidthSafeTop(decor.rootWindowInsets ?: insets)
            imeVisible = decor.keyboardIsVisible(insets)
        }

        private var homeStarted = false

        private fun homeView(name: String): View? {
            val id = activity.resources.externalIdentifier(name, "id", activity.packageName)
            return if (id > 0) decor.findViewById(id) else null
        }

        private fun waitingForHome(): Boolean {
            if (homeStarted || dialogWindow || !HostHome.matches(activity)) return false
            val tabs = homeView("bottom_navigation") ?: homeView("tab_host")
            if (tabs == null || !tabs.isShown || tabs.height <= 0 || homeSplashVisible { homeView(it) }) return true
            homeStarted = true
            return false
        }

        private fun restoreEditorStatus() {
            val saved = editorStatus ?: return
            editorStatus = null
            saved.restore()
        }

        private fun updateVideoEditor() {
            if (!requireBottomWindow) return
            val attrs = window.attributes
            val owner = activity.javaClass.name
            // Keep ownership when switching from the IME to emoji or danmaku style.
            videoEditor = visibility.started && activity.acceptsPortraitInsets() &&
                videoEditorWindow(owner, attrs.width, attrs.height, attrs.gravity, attrs.softInputMode) &&
                (videoEditor || decor.findFocus()?.onCheckIsTextEditor() == true || (imeVisible && decor.hasWindowFocus()))
            if (!videoEditor || settings.get()?.b("IMMERSIVE_STATUS_BAR") != true) {
                if (editorStatus != null && storyEditorSheet == null) restore()
                restoreEditorStatus()
                return
            }
            // Release any generic bottom-sheet reservation before taking the editor snapshot.
            if (editorStatus == null && applied && storyEditorSheet == null) restore()
            val saved = editorStatus ?: VideoEditorStatus(window).also { editorStatus = it }
            saved.apply()
        }

        private fun hasComposeCommentDock(): Boolean =
            composeDockOwnsInsets(activity) || ComposeCommentHook.ownsReply(activity)

        private fun isComposeResizeDialog(): Boolean = with(window.attributes) {
            !messageDialog && composeCommentEditorWindow(activity.javaClass.name, width, height, gravity, softInputMode)
        }

        fun eligible(): Boolean {
            if (videoEditor) return false
            if (waitingForHome()) return false
            if (keepExitAppearance) return true
            val config = settings.get() ?: return false
            // Compose may assign full-width/bottom positioning after Dialog.show().
            // Observe the live attributes rather than rejecting that window before layout.
            if (requireBottomWindow) {
                val attributes = window.attributes
                val fillsScreen = messageDialog && attributes.height == WindowManager.LayoutParams.MATCH_PARENT
                val atBottom = attributes.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM
                if (attributes.width != WindowManager.LayoutParams.MATCH_PARENT || (!atBottom && !fillsScreen)) return false
                // Opus and reply pages use the same resize dialog. Even a temporary
                // fitInsetsTypes write disables Android's implicit IME fit on this window.
                if (isComposeResizeDialog() && (opusDetailDialog || hasComposeCommentDock())) return false
                // The video comment dialog relies on adjustResize. Extending it behind the
                // navigation bar leaves its editor at the screen bottom under the IME.
                if ((imeVisible || activity.javaClass.name == STORY_ACTIVITY) && atBottom && videoDialogResizesForIme(
                        activity.javaClass.name, attributes.height, attributes.softInputMode
                    )) return false
            }
            val floating = Build.VERSION.SDK_INT >= 33 && when {
                storyDock != null -> config.b("VIDEO_GLASS_BOTTOM_BAR")
                dialogWindow -> false
                HostHome.matches(activity) -> config.b("HOME_GLASS_BOTTOM_BAR")
                else -> detailInsets.floating() && detailInsets.floatingSurface(decor)
            }
            // The resize editor is a separate window. Do not restore and re-extend
            // either of the underlying Story windows during its IME animation.
            val behindStoryEditor = storySheet || (storyInsets != null && !decor.hasWindowFocus())
            return visibility.needsNavigationInsets(config.b("NAVIGATION_EDGE_TO_EDGE"), floating) &&
                !activity.isDestroyed && (!imeVisible || behindStoryEditor || keyboard != null || hostOwnsMessageInsets) &&
                activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT &&
                !activity.isInPictureInPictureMode && !activity.isInMultiWindowMode &&
                decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0
        }

        fun lightBackground(): Boolean {
            val pageColor = when {
                webInsets != null -> webInsets.color() ?: pageInsets.surfaceColor()
                messageInsets == MessageNavigationInsets.Page -> pageInsets.surfaceColor()
                dialogWindow -> sheetInsets?.surfaceColor()
                else -> null
            }
            if (pageColor != null) return Color.luminance(pageColor) > .5
            if (storyInsets != null || detailInsets.darkSurface()) return false

            val background = content?.background as? ColorDrawable
            if (background != null) return Color.luminance(background.color) > .5
            val themed = TypedValue()
            if (window.context.theme.resolveAttribute(android.R.attr.colorBackground, themed, true) &&
                themed.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                return Color.luminance(themed.data) > .5
            }
            return activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        }

        fun navigationUi(ui: Int): Int {
            val layout = ui or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (keepKeyboardAppearance) return layout
            val light = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            return if (lightBackground()) layout or light else layout and light.inv()
        }

        private fun windowFlagsMask(): Int = FLAGS_MASK or
            (if (dialogWindow) WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else 0)

        private fun updateStatusPadding(root: View): Boolean {
            val ownsStatusBar = decor.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN != 0
            // The category toolbar shares its Compose root with the grid and expects a fitted window.
            val category = homeCategory && root is ViewGroup && root.childCount == 1 &&
                root.getChildAt(0).javaClass.name == "androidx.compose.ui.platform.ComposeView"
            val needsNativeInset = !ownsStatusBar &&
                (category || detailInsets.videoSurface() || hasReplyEditor(root, replyEditorId))
            return if (needsNativeInset) statusPadding.fit(root, statusInset) else statusPadding.release()
        }

        private fun captureWindow() {
            originalUi = decor.systemUiVisibility
            originalColor = window.navigationBarColor
            originalFlags = window.attributes.flags
            if (Build.VERSION.SDK_INT >= 28) originalDivider = window.navigationBarDividerColor
            if (Build.VERSION.SDK_INT >= 29) contrast = window.isNavigationBarContrastEnforced
            if (Build.VERSION.SDK_INT >= 30) {
                originalFitTypes = window.attributes.fitInsetsTypes
                originalAppearance = window.insetsController?.systemBarsAppearance ?: 0
            }
            applied = true
            decor.requestApplyInsets()
        }

        private fun extendWindow() {
            val ui = decor.systemUiVisibility
            val layout = navigationUi(ui)
            if (ui != layout) decor.systemUiVisibility = layout

            val mask = windowFlagsMask()
            val flags = mask and WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION.inv()
            if (window.attributes.flags and mask != flags) window.setFlags(flags, mask)
            if (window.navigationBarColor != Color.TRANSPARENT) window.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 28 && window.navigationBarDividerColor != Color.TRANSPARENT) {
                window.navigationBarDividerColor = Color.TRANSPARENT
            }
            if (Build.VERSION.SDK_INT >= 29 && window.isNavigationBarContrastEnforced) {
                window.isNavigationBarContrastEnforced = false
            }
            if (Build.VERSION.SDK_INT >= 30) {
                val attrs = window.attributes
                val bars = WindowInsets.Type.navigationBars()
                if (attrs.fitInsetsTypes and bars != 0) {
                    attrs.fitInsetsTypes = attrs.fitInsetsTypes and bars.inv()
                    window.attributes = attrs
                }
                window.insetsController?.let {
                    controllers[it] = this
                    updateHandleAppearance(it)
                }
            }
        }

        private fun clearSheetStrip() {
            decor.removeCallbacks(releaseSheetStrip)
            sheetStrip?.let { decor.overlay.remove(it) }
            sheetStrip = null
        }

        // Tapping the scrim removes the editor window before the IME finishes
        // fading. Keep the same backing on the surviving Story sheet until it
        // has drawn a focused frame with its own insets again.
        private fun coverSheetNavigation(color: Int) {
            if (bottomInset <= 0 || !decor.isLaidOut) return
            decor.removeCallbacks(releaseSheetStrip)
            val strip = sheetStrip ?: color.toDrawable().also {
                sheetStrip = it
                decor.overlay.add(it)
            }
            if (strip.color != color) strip.color = color
            strip.setBounds(0, decor.height - bottomInset, decor.width, decor.height)
        }

        // The comment editor outlives the IME. Paint its navigation strip to match
        // the sheet. Resize the content, not the window: the latter would expose
        // the dim layer under the gesture handle while the keyboard slides away.
        private fun styleCommentEditor(): Boolean {
            val sheet = storyEditorSheet?.takeIf { it.applied && it.decor.isShown }
                ?: if (editorStatus != null && Build.VERSION.SDK_INT >= 30) this else return false
            val attrs = window.attributes
            if (!visibility.started ||
                attrs.width != WindowManager.LayoutParams.MATCH_PARENT ||
                attrs.gravity and Gravity.VERTICAL_GRAVITY_MASK != Gravity.BOTTOM ||
                !videoDialogResizesForIme(activity.javaClass.name, attrs.height, attrs.softInputMode)) return false
            if (!applied) captureWindow()
            if (Build.VERSION.SDK_INT >= 30) {
                val nav = WindowInsets.Type.navigationBars()
                val ime = WindowInsets.Type.ime()
                // Setting fit types disables the implicit adjustResize projection.
                val fit = attrs.fitInsetsTypes and (nav or ime).inv()
                if (attrs.fitInsetsTypes != fit) {
                    attrs.fitInsetsTypes = fit
                    window.attributes = attrs
                }
            }
            val draw = WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
            if (attrs.flags and FLAGS_MASK != draw) window.setFlags(draw, FLAGS_MASK)
            val color = sheet.sheetInsets?.surfaceColor() ?: if (sheet.lightBackground()) Color.WHITE else Color.BLACK
            // Android fades its navigation color view independently of the IME.
            // Keep an opaque strip in the same frame as the editor instead.
            val nativeColor = if (Build.VERSION.SDK_INT >= 30) Color.TRANSPARENT else color
            if (window.navigationBarColor != nativeColor) window.navigationBarColor = nativeColor
            if (Build.VERSION.SDK_INT >= 29 && window.isNavigationBarContrastEnforced)
                window.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT >= 30 && decor.isLaidOut) {
                if (sheet !== this) sheet.coverSheetNavigation(color)
                val strip = editorStrip ?: color.toDrawable().also {
                    editorStrip = it
                    decor.overlay.add(it)
                }
                if (strip.color != color) strip.color = color
                strip.setBounds(0, decor.height - bottomInset, decor.width, decor.height)
                val bounds = activity.windowManager.currentWindowMetrics.bounds
                val root = decor.findViewById<View>(android.R.id.content)
                if (root != null && root.isLaidOut) {
                    root.getLocationOnScreen(editorLocation)
                    val keyboard = decor.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
                    val safe = maxOf(keyboard, bottomInset)
                    val overlap = editorLocation[1] + root.height - (bounds.bottom - safe)
                    sheetInsets?.apply(overlap.coerceIn(0, safe))
                }
            }
            if (Build.VERSION.SDK_INT >= 28 && window.navigationBarDividerColor != Color.TRANSPARENT)
                window.navigationBarDividerColor = Color.TRANSPARENT
            val light = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val ui = decor.systemUiVisibility
            val layout = if (Build.VERSION.SDK_INT >= 30) ui or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION else ui
            val target = if (Color.luminance(color) > .5) layout or light else layout and light.inv()
            if (ui != target) decor.systemUiVisibility = target
            return true
        }

        fun update(): Boolean {
            if (changing || failed) return false
            changing = true
            try {
                val insets = decor.rootWindowInsets
                insets?.let(::captureInsets)
                if (sheetStrip != null && !imeVisible && decor.hasWindowFocus()) {
                    decor.removeCallbacks(releaseSheetStrip)
                    decor.postOnAnimation(releaseSheetStrip)
                }
                updateVideoEditor()
                if (styleCommentEditor()) return false
                if (!eligible()) {
                    restore()
                    return false
                }
                if (!applied) captureWindow()
                extendWindow()
                FeatureProbe.NAV.applied()
                if (keepKeyboardInsets) {
                    val sheet = sheetInsets ?: return false
                    val covered = if (Build.VERSION.SDK_INT >= 30) keyboard?.coveredBottom(insets) ?: 0 else 0
                    return sheet.apply(maxOf(0, bottomInset - covered))
                }
                // Prepare the window before its first layout; defer measured safe distances.
                val next: View? = decor.findViewById(android.R.id.content)
                if (next == null || !next.isLaidOut) return false
                // LAYOUT_HIDE_NAVIGATION can remove the top fit even on displays without a navigation bar.
                if (bottomInset <= 0) return homeCategory && updateStatusPadding(next)
                if (next !== content) {
                    releasePageInsets()
                    content = next
                }
                if (dialogWindow) {
                    // The floating Story input already avoids system gestures and
                    // DetailScrollViewport reserves the last row. Padding the sheet
                    // as well would paint a solid footer over both comment lists.
                    val floatingComment = Build.VERSION.SDK_INT >= 33 && storyDock?.video != null
                    return sheetInsets!!.apply(if (floatingComment) 0 else bottomInset)
                }
                val resized = applyContentInsets(next)
                return updateStatusPadding(next) || resized
            } catch (e: Throwable) {
                restore()
                restoreEditorStatus()
                failed = true
                FeatureProbe.NAV.failed("布局失败")
                HookRuntime.log(("[BiliCharm] NAVIGATION_EDGE_BYPASS: " + e.javaClass.getSimpleName()))
            } finally {
                changing = false
            }
            return false
        }

        @androidx.annotation.RequiresApi(30)
        private fun updateHandleAppearance(controller: WindowInsetsController) {
            if (keepKeyboardAppearance) return
            val lightHandle = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val isLight = controller.systemBarsAppearance and lightHandle == lightHandle
            val wantsLight = lightBackground()
            if (isLight != wantsLight) controller.setSystemBarsAppearance(if (wantsLight) lightHandle else 0, lightHandle)
        }

        private fun applyContentInsets(view: View): Boolean {
            storyInsets?.let { story ->
                if (story.bind(view)) {
                    pageInsets.restore()
                    return story.apply(view, decor.height, bottomInset)
                }
            }
            if (hostOwnsMessageInsets) {
                // Compose gets the real Insets so its lists and IME-aware composer can lay themselves out.
                messageTouch.place(view, if (imeVisible) 0 else bottomInset)
                return false
            }
            webInsets?.let { web ->
                web.findView(view)?.let { candidate ->
                    if (!web.needsPageInset) pageInsets.restore()
                    val changed = web.apply(view, candidate, bottomInset)
                    return if (web.needsPageInset) pageInsets.apply(view, bottomInset, window) else changed
                }
                web.restore()
            }
            if (activity.javaClass.name.startsWith("com.bilibili.search")) {
                pagerInsets.applySearch(view, bottomInset)?.let { changed ->
                    pageInsets.restore()
                    return changed
                }
            }
            val nativeHome = mainInsets.bind(view)
            val composeHome = !nativeHome && composeHomeInsets.bind(view)
            val settingsPage = !nativeHome && !composeHome && settingsInsets.bind(view)
            val details = !nativeHome && !composeHome && !settingsPage && detailInsets.bind(view)
            val quickConsume = activity.javaClass.name == "com.bilibili.bplus.followinglist.quick.consume.QuickConsumeActivity"
            val opusDock = hasComposeCommentDock()
            if (!quickConsume && !composeHome && !opusDock &&
                !nativeHome && !settingsPage && !details) {
                return pageInsets.apply(view, bottomInset, window)
            }
            pageInsets.restore()
            return when {
                quickConsume -> pagerInsets.applyQuickConsume(view, bottomInset)
                composeHome -> composeHomeInsets.apply(bottomInset)
                opusDock -> false
                nativeHome -> {
                    val floating = Build.VERSION.SDK_INT >= 33 &&
                        settings.get().b("HOME_GLASS_BOTTOM_BAR") && activity.acceptsPortraitInsets()
                    mainInsets.apply(bottomInset, floating)
                }
                settingsPage -> settingsInsets.apply(bottomInset)
                else -> detailInsets.apply(view, bottomInset)
            }
        }

        private fun releasePageInsets() {
            content = null
            messageTouch.release()
            statusPadding.release()
            pagerInsets.restore()
            webInsets?.restore()
            storyInsets?.restore()
            pageInsets.restore()
            detailInsets.restore()
            settingsInsets.restore()
            composeHomeInsets.restore()
            mainInsets.restore()
        }

        private fun restore() {
            if (Build.VERSION.SDK_INT >= 30) keyboard?.reset()
            if (!applied) {
                return
            }
            var previous: Boolean = changing
            changing = true
            applied = false
            try {
                editorStrip?.let { decor.overlay.remove(it) }
                editorStrip = null
                clearSheetStrip()
                releasePageInsets()
                sheetInsets?.restore()
                window.navigationBarColor = originalColor
                if (Build.VERSION.SDK_INT >= 28) window.navigationBarDividerColor = originalDivider
                window.setFlags(originalFlags, windowFlagsMask())
                decor.systemUiVisibility = (decor.systemUiVisibility and UI_MASK.inv()) or (originalUi and UI_MASK)
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = contrast
                if (Build.VERSION.SDK_INT >= 30) {
                    val attrs = window.attributes
                    val bars = if (storyEditorSheet != null || editorStatus != null) WindowInsets.Type.navigationBars() or WindowInsets.Type.ime()
                        else WindowInsets.Type.navigationBars()
                    attrs.fitInsetsTypes = (attrs.fitInsetsTypes and bars.inv()) or (originalFitTypes and bars)
                    window.attributes = attrs
                    window.insetsController?.setSystemBarsAppearance(originalAppearance,
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
                }
                decor.requestApplyInsets()
            } catch (e: Throwable) {
                HookRuntime.log(("[BiliCharm] NAVIGATION_EDGE_RESTORE: " + e.javaClass.getSimpleName()))
            } finally {
                changing = previous
            }
        }
    }

    companion object {
        private val UI_MASK: Int = (View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        private val FLAGS_MASK: Int = (WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    }
}
