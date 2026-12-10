package com.weinaoa.bilicharm

import android.app.Activity
import android.content.*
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
    private val transitions = WeakHashMap<Activity, Request>()

    private val failed: AtomicBoolean = AtomicBoolean()

    private val main: Handler = Handler(Looper.getMainLooper())

    private var api: Api? = null

    private var traceCount: Int = 0

    private fun trace(reason: String) {
        lastTrace = reason
        lastTraceTime = System.currentTimeMillis()
        android.util.Log.i("BiliCharmGesture", reason)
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
                        for (candidate in bridge.findMethod {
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
        if ((Looper.myLooper() != Looper.getMainLooper())) {
            return
        }
        var detector: Any? = param.thisObject
        var event: MotionEvent = (param.args[0] as MotionEvent)
        var action: Int = event.getActionMasked()
        var config: Config? = settings.get()
        if (!(config)!!.b("FULLSCREEN_GESTURE")) {
            presses.remove(detector)
            var pending: FullscreenSwipe? = swipes.remove(detector)
            if ((pending != null)) {
                (pending)!!.reset()
            }
            return
        }
        var swipe: FullscreenSwipe? = swipes.get(detector)
        if ((action == MotionEvent.ACTION_DOWN)) {
            swipe = FullscreenSwipe()
            swipes.put(detector, swipe)
            val context = ((api)!!.getContext.invoke((api)!!.container.get(detector)) as Context)
            presses[detector] = NativePressGate(event.x,event.y,(FullscreenSwipe.PAN_SLOP_DP * context.resources.displayMetrics.density).toInt())
        }
        if ((swipe == null)) {
            return
        }
        if (((action == MotionEvent.ACTION_UP) || (action == MotionEvent.ACTION_CANCEL))) {
            trace((((((if ((action == MotionEvent.ACTION_CANCEL)) "cancel " else "up ")) + (swipe)!!.diagnostic()) + " reverse=") + (config)!!.b("FULLSCREEN_GESTURE_REVERSE")))
            if ((traceCount++ < 80)) {
                HookRuntime.log((((("[BiliCharm] GESTURE_TRACE " + ((if ((action == MotionEvent.ACTION_CANCEL)) "cancel " else "up "))) + (swipe)!!.diagnostic()) + " reverse=") + (config)!!.b("FULLSCREEN_GESTURE_REVERSE")))
            }
            val release = swipe.end()
            if (release.consume) {
                param.setResult(true)
            }
            swipes.remove(detector)
            presses.remove(detector)
            return
        }
        if (((action == MotionEvent.ACTION_POINTER_DOWN) || (action == MotionEvent.ACTION_POINTER_UP))) {
            if ((swipe)!!.cancelPointers().consume()) {
                param.setResult(true)
            }
            return
        }
        var player: Any? = (api)!!.container.get(detector)
        if ((player == null)) {
            (swipe)!!.reset()
            return
        }
        var context: Context = ((api)!!.getContext.invoke(player) as Context)
        var activity: Activity? = findActivity(context)
        var control: Any? = (api)!!.getControl.invoke(player)
        if ((control == null)) {
            (swipe)!!.reset()
            return
        }
        var screen: Int = screen(control)
        var full: Boolean = (screen == 1)
        var allowed: Boolean = (((((((((config)!!.b("FULLSCREEN_GESTURE") && !(api)!!.isLocked(detector)) && (screen >= 0)) && (activity != null)) && !(activity)!!.isFinishing()) && !(activity)!!.isDestroyed()) && !(activity)!!.isInPictureInPictureMode()) && ((api)!!.enabled.invoke(control) as Boolean)) && ((api)!!.getDelegate.invoke(control) != null))
        allowed = allowed && activity != null && !transitioning(activity)
        if ((action == MotionEvent.ACTION_DOWN)) {
            var density: Float = context.getResources().getDisplayMetrics().density
            trace(((((("touch-start screen=" + screen) + " allowed=") + allowed) + " locked=") + (api)!!.isLocked(detector)))
            (swipe)!!.down(event.getX(), event.getY(), (((api)!!.width.invoke(detector) as Int).toFloat()), (((api)!!.height.invoke(detector) as Int).toFloat()), density, full, (config)!!.b("FULLSCREEN_GESTURE_REVERSE"), (allowed && (event.getPointerCount() == 1)))
            return
        }
        if ((action != MotionEvent.ACTION_MOVE)) {
            return
        }
        if(presses[detector]?.move(event.x,event.y) == false) return
        var decision: FullscreenSwipe.Decision = (swipe)!!.move(event.getX(), event.getY(), event.getPointerCount(), allowed, full)
        if (decision.cancelNative()) {
            DiagnosticLogs.record("GESTURE_CANCEL_NATIVE", "reason=${swipe.diagnostic()} elapsed=${event.eventTime-event.downTime}")
            var cancel: MotionEvent = MotionEvent.obtain(event)
            cancel.setAction(MotionEvent.ACTION_CANCEL)
            try {
                HookRuntime.invokeOriginalMethod((api)!!.touch, detector, arrayOf(cancel))
            } finally {
                cancel.recycle()
            }
        }
        if (decision.consume()) {
            param.setResult(true)
        }
        if ((decision.target() >= 0)) {
            commit(detector, Request(control, activity!!, decision.target()))
        }
    }

    private fun transitioning(activity: Activity): Boolean =
        transitions.containsKey(activity)

    private fun commit(detector: Any?, request: Request) {
        val activity = request.activity
        if (transitioning(activity)) return
        transitions[activity] = request
        main.post {
            try {
                if (!settings.get().b("FULLSCREEN_GESTURE") || activity.isFinishing ||
                    activity.isDestroyed || !activity.hasWindowFocus() || activity.isInPictureInPictureMode ||
                    api!!.isLocked(detector) ||
                    api!!.getControl.invoke(api!!.container.get(detector)) !== request.control ||
                    !((api!!.enabled.invoke(request.control)) as Boolean) || screen(request.control) != 1 - request.target) {
                    transitions.remove(activity)
                    return@post
                }
                if (request.target == 1) {
                    val delegate = api!!.getDelegate.invoke(request.control)
                    if (delegate == null) { transitions.remove(activity); return@post }
                    api!!.enter.invoke(delegate)
                } else {
                    activity.onBackPressed()
                }
                HookRuntime.log("[BiliCharm] GESTURE_REQUEST ${if (request.target == 1) "enter" else "exit"} during-move pili")
                awaitLayout(request, SystemClock.uptimeMillis(), 0)
            } catch (error: Throwable) {
                transitions.remove(activity)
                if (failed.compareAndSet(false, true)) HookRuntime.log("[BiliCharm] GESTURE_BYPASS action: $error")
            }
        }
    }

    private fun awaitLayout(request: Request, started: Long, stable: Int) {
        main.postDelayed({
            val activity = request.activity
            if (transitions[activity] !== request) return@postDelayed
            if (activity.isFinishing || activity.isDestroyed) {
                transitions.remove(activity)
                return@postDelayed
            }
            val decor = activity.window.decorView
            val settled = runCatching {
                val orientation = activity.resources.configuration.orientation
                val rotated = if (orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                    decor.width > decor.height else decor.height > decor.width
                screen(request.control) == request.target && !decor.isLayoutRequested &&
                    rotated &&
                    (request.target != 0 || (activity.resources.configuration.orientation ==
                        android.content.res.Configuration.ORIENTATION_PORTRAIT && decor.height > decor.width))
            }.getOrDefault(false)
            val count = if (settled) stable + 1 else 0
            if (count >= 3 || SystemClock.uptimeMillis() - started >= 1600L) {
                transitions.remove(activity)
                trace("transition target=${request.target} settled=$settled size=${decor.width}x${decor.height}")
            } else awaitLayout(request, started, count)
        }, 80L)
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
