package com.weinaoa.bilicharm

import android.app.Activity
import android.content.*
import android.content.pm.ActivityInfo
import android.os.*
import android.view.*
import java.lang.reflect.*
import java.util.*
import java.util.function.Supplier
import java.util.concurrent.atomic.AtomicBoolean

/**

 * 8.95 adapter. Uses native player state/delegate and the native back-button action.

 */
class FullscreenGestureHook {
    private lateinit var settings: Supplier<Config>

    private val swipes: MutableMap<Any?, FullscreenSwipe> = WeakHashMap()
    private val presses = WeakHashMap<Any?, NativePressGate>()
    private data class Request(val control: Any, val activity: Activity, val target: Int)
    private val transitions = WeakHashMap<Any, FullscreenTransition>()
    private val inlineOrientation = WeakHashMap<Activity, Int>()

    private val failed: AtomicBoolean = AtomicBoolean()

    private val main: Handler = Handler(Looper.getMainLooper())

    private var api: Api? = null

    private fun trace(reason: String) {
        lastTrace = reason
        lastTraceTime = System.currentTimeMillis()
    }

    constructor(settings: Supplier<Config>) {
        this.settings = settings
    }

    /**
     * Kept separately so the actual APK signatures can be verified without Xposed.
     */
    class Api {
        lateinit var detector: Class<*>

        lateinit var container: Field
        lateinit var locked: Field

        lateinit var touch: Method
        private var inner: Field? = null
        private var disabled: Field? = null
        lateinit var width: Method
        lateinit var height: Method
        lateinit var getControl: Method
        lateinit var getContext: Method
        lateinit var getState: Method
        lateinit var getDelegate: Method
        lateinit var enter: Method
        lateinit var enabled: Method

        fun isLocked(instance: Any?): Boolean {
            if (disabled?.getBoolean(instance) == true) return true
            val holder = inner ?: return locked.getBoolean(instance)
            return holder.get(instance)?.let(locked::getBoolean) ?: true
        }

        internal constructor(dex: HostDex) {
            val loader = dex.loader
            val player = Class.forName("tv.danmaku.biliplayerv2.PlayerContainer", false, loader)
            val control = Class.forName("tv.danmaku.biliplayerv2.service.IControlContainerService", false, loader)
            val delegate = Class.forName("tv.danmaku.biliplayerv2.service.ScreenOrientationDelegate", false, loader)
            val dispatch = dex.method("player gesture dispatch") {
                searchPackages("com.bilibili.playerbizcommon.gesture")
                matcher {
                    paramTypes(MotionEvent::class.java)
                    returnType("boolean")
                    usingStrings("mResizeGestureDetector", "mCustomGestureDetector")
                }
            }
            touch = dispatch.getMethodInstance(loader)
            detector = touch.declaringClass
            if (dex.known895) {
                val lock = dispatch.usingFields.first()
                require(lock.usingType.isRead() && lock.field.className == detector.name && lock.field.typeName == "boolean")
                locked = lock.field.getFieldInstance(loader)
                val constructor = dex.method("player gesture viewport constructor") {
                    matcher { declaredClass(detector); name("<init>"); paramTypes(player.name, "int", "int") }
                }
                val dimensions = constructor.usingFields.filter {
                    it.usingType.isWrite() && it.field.className == detector.name && it.field.typeName == "int"
                }.map { it.field.descriptor }
                require(dimensions.size == 2 && dimensions[0] != dimensions[1])
                fun getter(field: String): Method {
                    val hits = mutableListOf<Method>()
                    dex.each { bridge ->
                        for (candidate in bridge.findMethod("gesture dimensions") {
                            matcher { declaredClass(detector); paramCount(0); returnType("int") }
                        }) {
                            val read = candidate.usingFields.singleOrNull() ?: continue
                            if (read.usingType.isRead() && read.field.descriptor == field && candidate.invokes.isEmpty())
                                hits += candidate.getMethodInstance(loader)
                        }
                    }
                    return hits.single()
                }
                width = getter(dimensions[0])
                height = getter(dimensions[1])
            } else {
                width = detector.getMethod("getGestureWidth")
                height = detector.getMethod("getGestureHeight")
                val forbid = dex.method("disable inner touch") {
                    matcher { declaredClass(detector); name("forbiddenInnerTouchEvent"); paramTypes("boolean") }
                }
                val fields = forbid.usingFields
                val holder = fields.first { it.field.className == detector.name && it.field.typeName !in
                    listOf("int", "boolean") }.field.getFieldInstance(loader)
                inner = holder.apply { isAccessible = true }
                locked = fields.first { it.usingType.isWrite() && it.field.className == holder.type.name &&
                    it.field.typeName == "boolean" }.field.getFieldInstance(loader)
                disabled = dispatch.usingFields.first().field.getFieldInstance(loader).apply {
                    require(declaringClass == detector && type == Boolean::class.javaPrimitiveType)
                    isAccessible = true
                }
            }
            container = detector.declaredFields.single { it.type == player }
            require(touch.returnType == Boolean::class.javaPrimitiveType && locked.type == Boolean::class.javaPrimitiveType &&
                listOf(width, height).all { it.returnType == Int::class.javaPrimitiveType })
            listOf(container, locked).forEach { it.isAccessible = true }
            getControl = player.getMethod("getControlContainerService")
            getContext = player.getMethod("getContext")
            getState = control.getMethod("getScreenModeType")
            getDelegate = control.getMethod("getScreenOrientationDelegate")
            enabled = control.getMethod("isControllerEnable")
            enter = delegate.getMethod("enterFullScreen")
        }
    }

    @Throws(ReflectiveOperationException::class)
    internal fun install(dex: HostDex) {
        active = java.lang.ref.WeakReference(this)
        api = Api(dex)
        HookRuntime.hookMethod((api)!!.touch, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    dispatch(param)
                } catch (e: Throwable) {
                    var s: FullscreenSwipe? = swipes.remove(param.thisObject)
                    if ((s != null)) {
                        (s)!!.reset()
                    }
                    if (failed.compareAndSet(false, true)) {
                        HookRuntime.log(("[BiliCharm] GESTURE_BYPASS: " + e))
                    }
                }
            }
        })
        HookRuntime.log("[BiliCharm] GESTURE_READY centre swipe (setting controls activation)")
    }

    @Throws(Throwable::class)
    private fun dispatch(param: MethodHook.MethodHookParam) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val detector = param.thisObject
        val event = param.args[0] as MotionEvent
        val action = event.actionMasked
        val config = settings.get()
        if (!config.b("FULLSCREEN_GESTURE")) {
            presses.remove(detector)
            swipes.remove(detector)
            return
        }
        val swipe = if (action == MotionEvent.ACTION_DOWN) {
            presses.remove(detector)
            FullscreenSwipe().also { swipes[detector] = it }
        } else swipes[detector] ?: return

        when (action) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Android may batch away every useful MOVE in a short flick.
                if (action == MotionEvent.ACTION_UP && swipe.finalConsumption() == null &&
                    presses[detector]?.acceptRelease(event.x, event.y, event.eventTime - event.downTime,
                        ViewConfiguration.getLongPressTimeout()) == true) {
                    processSample(param, detector, event, swipe, config)
                }
                val end = if (action == MotionEvent.ACTION_CANCEL) "cancel" else "up"
                trace("$end ${swipe.diagnostic()} reverse=${config.b("FULLSCREEN_GESTURE_REVERSE")}")
                if (swipe.end().consume) param.setResult(true)
                swipes.remove(detector)
                presses.remove(detector)
                return
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                if (swipe.cancelPointers().consume) param.setResult(true)
                return
            }
            MotionEvent.ACTION_MOVE -> {
                // Once ownership is final, no more host lookups until the next DOWN.
                swipe.finalConsumption()?.let {
                    if (it) param.setResult(true)
                    return
                }
                if (presses[detector]?.move(event.x, event.y) != true) return
            }
            MotionEvent.ACTION_DOWN -> Unit
            else -> return
        }

        processSample(param, detector, event, swipe, config)
    }

    private fun processSample(param: MethodHook.MethodHookParam, detector: Any?, event: MotionEvent,
                              swipe: FullscreenSwipe, config: Config) {
        val host = api ?: return
        val player = host.container.get(detector) ?: return swipe.reset()
        val control = host.getControl.invoke(player) ?: return swipe.reset()
        val context = host.getContext.invoke(player) as Context
        val activity = findActivity(context)
        val screen = screen(control)
        val full = screen == 1
        val allowed = screen >= 0 && activity != null && !activity.isFinishing &&
            !activity.isDestroyed && !activity.isInPictureInPictureMode && !host.isLocked(detector) &&
            transitions[control]?.blocks(screen, SystemClock.uptimeMillis()) != true &&
            host.enabled.invoke(control) as Boolean && host.getDelegate.invoke(control) != null
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val density = context.resources.displayMetrics.density
            presses[detector] = NativePressGate(event.x, event.y, (FullscreenSwipe.PAN_SLOP_DP * density).toInt())
            // NativePressGate handles slop. Preserve DOWN for single-move swipes.
            swipe.down(event.x, event.y, (host.width.invoke(detector) as Int).toFloat(),
                (host.height.invoke(detector) as Int).toFloat(), density, full,
                config.b("FULLSCREEN_GESTURE_REVERSE"), allowed && event.pointerCount == 1,
                panSlopDp = 0f, nativePan = true)
            return
        }

        val decision = swipe.move(event.x, event.y, event.pointerCount, allowed, full)
        if (decision.cancelNative) {
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            try {
                HookRuntime.invokeOriginalMethod(host.touch, detector, arrayOf(cancel))
            } finally {
                cancel.recycle()
            }
        }
        if (decision.consume) param.setResult(true)
        if (decision.target >= 0 && activity != null) {
            commit(detector, Request(control, activity, decision.target))
        }
    }

    private fun commit(detector: Any?, request: Request) {
        val activity = request.activity
        val transition = FullscreenTransition(request.target, SystemClock.uptimeMillis())
        transitions[request.control] = transition
        main.post {
            if (transitions[request.control] !== transition) return@post
            try {
                if (!settings.get().b("FULLSCREEN_GESTURE") || activity.isFinishing ||
                    activity.isDestroyed || !activity.hasWindowFocus() || activity.isInPictureInPictureMode ||
                    api!!.isLocked(detector) ||
                    api!!.getControl.invoke(api!!.container.get(detector)) !== request.control ||
                    !((api!!.enabled.invoke(request.control)) as Boolean) || screen(request.control) != 1 - request.target) {
                    transitions.remove(request.control)
                    return@post
                }
                if (request.target == 1) {
                    val delegate = api!!.getDelegate.invoke(request.control)
                    if (delegate == null) { transitions.remove(request.control); return@post }
                    val decor = activity.window.decorView
                    if (decor.height > decor.width && !activity.isInMultiWindowMode) {
                        inlineOrientation[activity] = activity.requestedOrientation
                    } else inlineOrientation.remove(activity)
                    api!!.enter.invoke(delegate)
                } else {
                    exitFullscreen(detector, request, transition)
                }
                FeatureProbe.VIDEO_GESTURE.applied()
                HookRuntime.log("[BiliCharm] GESTURE_REQUEST ${if (request.target == 1) "enter" else "exit"} during-move pili")
            } catch (error: Throwable) {
                transitions.remove(request.control)
                if (failed.compareAndSet(false, true)) HookRuntime.log("[BiliCharm] GESTURE_BYPASS action: $error")
            }
        }
    }

    // PiliPlus resets rotation before publishing the inline state. Here the host
    // owns that state: let it react to rotation first and never back out twice.
    private fun exitFullscreen(detector: Any?, request: Request, transition: FullscreenTransition) {
        val activity = request.activity
        val decor = activity.window.decorView
        val owner = activity.javaClass.name
        val control = request.control
        val original = inlineOrientation.remove(activity)
        if ((owner != UNITED_VIDEO && owner != UNITED_PLAYLIST) || activity.isInMultiWindowMode ||
            !decor.isAttachedToWindow || decor.width <= decor.height ||
            (api!!.getState.invoke(control) as? Enum<*>)?.name != "LANDSCAPE_FULLSCREEN" ||
            (original == null && activity.resources.configuration.smallestScreenWidthDp >= 600)) {
            activity.onBackPressed()
            return
        }

        val before = activity.requestedOrientation
        val portrait = when (original) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> original
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val exit = LandscapeExit()
        val host = api!!
        val observer = decor.viewTreeObserver
        val finish = object : Runnable, ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (decor.height <= decor.width) return true
                // Keep the last landscape buffer until native back can lay out the
                // inline player. Never present the intermediate portrait fullscreen.
                observer.removeOnPreDrawListener(this)
                main.post(this)
                return transitions[control] !== transition || !activity.hasWindowFocus() ||
                    runCatching { screen(control) != 1 }.getOrDefault(true)
            }

            val fallback = Runnable { complete(true) }
            override fun run() = complete(false)

            fun clear() {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                main.removeCallbacks(this)
                main.removeCallbacks(fallback)
            }

            private fun complete(timeout: Boolean) {
                if (transitions[control] !== transition || activity.isDestroyed || activity.isFinishing) {
                    clear()
                    return
                }
                try {
                    val current = decor.isAttachedToWindow && !activity.isInMultiWindowMode &&
                        !activity.isInPictureInPictureMode && settings.get().b("FULLSCREEN_GESTURE") &&
                        host.getControl.invoke(host.container.get(detector)) === control
                    if (!current) {
                        clear()
                        return
                    }
                    val state = screen(control)
                    // Focus can lag behind the first portrait layout during rotation.
                    if (state == 1 && !timeout && !activity.hasWindowFocus()) {
                        main.postDelayed(this, 16L)
                        return
                    }
                    val action = exit.advance(current, state, decor.height > decor.width, timeout)
                    if (action == LandscapeExit.Action.WAIT) return
                    clear()
                    val back = action == LandscapeExit.Action.BACK && activity.hasWindowFocus() &&
                        !host.isLocked(detector) && host.enabled.invoke(control) as Boolean
                    if (back) activity.onBackPressed()
                    // Respect any orientation policy the host installed during back.
                    if (!activity.isFinishing && !activity.isDestroyed && activity.requestedOrientation == portrait) {
                        if (state == 0 || (back && screen(control) == 0)) {
                            if (original != null && original != portrait) activity.requestedOrientation = original
                        } else if (!back && state == 1) {
                            activity.requestedOrientation = before
                            transitions.remove(control)
                        }
                    }
                } catch (error: Throwable) {
                    clear()
                    transitions.remove(control)
                    HookRuntime.log("[BiliCharm] GESTURE_EXIT_BYPASS: $error")
                }
            }
        }
        observer.addOnPreDrawListener(finish)
        main.postDelayed(finish.fallback, 450L)
        try {
            activity.requestedOrientation = portrait
        } catch (error: RuntimeException) {
            finish.clear()
            HookRuntime.log("[BiliCharm] GESTURE_ROTATION_BYPASS: $error")
            if (screen(control) == 1) activity.onBackPressed()
        }
    }

    @Throws(ReflectiveOperationException::class)
    private fun screen(control: Any?): Int {
        var value: Any? = (api)!!.getState.invoke(control)
        var name: String = (if (value is Enum<*>) ((value as Enum<*>)).name else "")
        if (name.equals("THUMB")) {
            return 0
        }
        if ((name.equals("LANDSCAPE_FULLSCREEN") || name.equals("VERTICAL_FULLSCREEN"))) {
            return 1
        }
        return -1
    }

    companion object {
        private var active = java.lang.ref.WeakReference<FullscreenGestureHook>(null)

        fun nativeLongPressStarted() {
            val hook = active.get() ?: return
            val mainThread = Looper.myLooper() == Looper.getMainLooper()
            DiagnosticLogs.record("GESTURE_NATIVE_HOLD", "native speed manager accepted main=$mainThread")
            if(mainThread) hook.presses.values.forEach { it.nativePress() }
        }

        @Volatile @JvmField var lastTrace: String = "尚未收到播放器手势"

        @Volatile @JvmField var lastTraceTime: Long = 0L

        @JvmStatic private fun findActivity(context: Context?): Activity? {
            var context = context

            run {
                var i: Int = 0
                while (((i < 12) && (context != null))) {
                    if (context is Activity) {
                        return (context as Activity)
                    }
                    if (!(context is ContextWrapper)) {
                        return null
                    }
                    var next: Context = ((context as ContextWrapper)).getBaseContext()
                    if ((next === context)) {
                        return null
                    }
                    context = next
                    i++
                }
            }
            return null
        }
    }
}
