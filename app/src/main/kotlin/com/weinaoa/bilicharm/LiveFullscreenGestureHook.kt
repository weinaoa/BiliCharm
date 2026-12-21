/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import java.util.WeakHashMap
import java.lang.ref.WeakReference
import java.util.function.Supplier

/** Live adapter. BiliRoaming's pager-interception approach; native screen-mode actions. */
internal class LiveFullscreenGestureHook(private val settings: Supplier<Config>) {
    private data class Gesture(val swipe: FullscreenSwipe, val room: Long)
    private val gestures = WeakHashMap<View, Gesture>()
    private val nativeFullscreenButtons = WeakHashMap<Activity, WeakReference<View>>()
    private val transitions = WeakHashMap<Activity, Any>()
    private val lockModels = WeakHashMap<Activity, WeakReference<Any>>()
    private val main = Handler(Looper.getMainLooper())
    private var failureLogged = false
    private var controllerId = 0

    private fun viewport(view: View): android.graphics.Rect? {
        if (controllerId == 0) controllerId = view.resources.externalIdentifier("fl_play_controller", "id", "tv.danmaku.bili")
        if (controllerId == 0) return null
        val controls = view.findViewById<View>(controllerId) ?: return null
        if (!controls.isShown || controls.width <= 0 || controls.height <= 0) return null
        val point = IntArray(2)
        controls.getLocationOnScreen(point)
        return android.graphics.Rect(point[0], point[1], point[0] + controls.width, point[1] + controls.height)
    }

    fun install(dex: HostDex) {
        val loader = dex.loader
        val player = loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.container.LiveRoomPlayerContainerView")
        val vm = loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.LiveRoomPlayerViewModel")
        val liveData = loader.loadClass("androidx.lifecycle.LiveData")
        val getValue = liveData.getMethod("getValue")
        val widgets = "com.bilibili.bililive.room.ui.roomv3.player.controller.widget"
        val zoomWidget = dex.method("live zoom widget tag") {
            searchPackages(widgets)
            matcher { returnType("java.lang.String"); paramCount(0); usingStrings("LiveZoomWidgetV3") }
        }.getMethodInstance(loader).declaringClass
        val zoomFactory: java.lang.reflect.Method
        val lockFactory: java.lang.reflect.Method
        val lockModel: java.lang.reflect.Field
        val lockState: (Any) -> Any?
        if (dex.known895) {
            val click = dex.method("live lock click") {
                searchPackages(widgets)
                matcher { returnType("void"); paramCount(2); usingStrings("live.live-room-detail.player.lock-screen.click") }
            }
            val lockWidget = click.getMethodInstance(loader).declaringClass
            fun factory(widget: Class<*>) = widget.methods.single {
                it.returnType == View::class.java && it.parameterTypes.contentEquals(arrayOf(Context::class.java))
            }
            zoomFactory = factory(zoomWidget)
            lockFactory = factory(lockWidget)
            val state = click.invokes.distinctBy { it.descriptor }.single {
                it.paramCount == 0 && it.returnTypeName == "com.bilibili.bililive.infra.arch.jetpack.liveData.SafeMutableLiveData"
            }
            val getter = state.getMethodInstance(loader)
            lockModel = click.usingFields.map { it.field }.distinctBy { it.descriptor }.single {
                it.className == lockWidget.name && it.typeName == state.className
            }.getFieldInstance(loader)
            lockState = { getter.invoke(it) }
        } else {
            lockFactory = dex.method("live lock view factory") {
                searchPackages(widgets)
                matcher { returnType("android.view.View"); paramCount(0); usingStrings("mLockParent") }
            }.getMethodInstance(loader)
            // Both widgets implement the same host view-factory contract.
            zoomFactory = zoomWidget.getMethod(lockFactory.name).also { check(it.returnType == View::class.java) }
            val bind = dex.method("live lock state binding") {
                matcher { declaredClass(lockFactory.declaringClass); returnType("void"); paramCount(0)
                    usingStrings("LiveLockWidget", " was not injected !") }
            }
            val fields = bind.usingFields.map { it.field.getFieldInstance(loader) }.distinct()
            val state = fields.single { liveData.isAssignableFrom(it.type) }.apply { isAccessible = true }
            lockModel = fields.single { it.declaringClass == lockFactory.declaringClass && it.type == state.declaringClass }
            lockState = { state.get(it) }
        }
        lockModel.isAccessible = true
        val lockWidget = lockModel.declaringClass
        fun locked(host: Activity): Boolean = lockModels[host]?.get()?.let {
            lockModel.get(it)?.let(lockState)?.let { data -> getValue.invoke(data) == true }
        } ?: false
        val pager = loader.loadClass("com.bilibili.bililive.room.ui.roomv3.vertical.widget.LiveVerticalPagerView")
        val recyclerBase = loader.loadClass("androidx.recyclerview.widget.RecyclerView")
        val recycler = pager.declaredFields.single { recyclerBase.isAssignableFrom(it.type) }.type
        val model = player.declaredFields.single { it.type == vm }.apply { isAccessible = true }
        val getBridge = player.getDeclaredMethod("getPlayerCommonBridge").apply { isAccessible = true }
        val bridge = getBridge.returnType
        val getWidth = bridge.getMethod("getVideoWidth")
        val getHeight = bridge.getMethod("getVideoHeight")
        val getMode = vm.getMethod("getScreenMode")
        val getRoom = vm.getMethod("getRoomId")
        val living = vm.getMethod("isLiving")
        val touch = player.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)

        // Returning to the right pane changes local X while the finger is still down.
        // The room's horizontal clear-screen handler must not reuse that same swipe.
        val fullscreenTouches = WeakHashMap<Activity, Long>()
        runCatching {
            val clearTouch = dex.method("live room clear screen touch") {
                searchPackages("com.bilibili.bililive.room")
                matcher {
                    name("onTouchEvent")
                    paramTypes("android.view.MotionEvent")
                    returnType("boolean")
                    usingStrings("LiveRoomTouchEventDelegate", "checkShowTopicList event=")
                }
            }.getMethodInstance(loader)
            check(android.view.ViewGroup::class.java.isAssignableFrom(clearTouch.declaringClass))
            HookRuntime.hookMethod(clearTouch, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    if (fullscreenTouches.isEmpty()) return
                    val event = p.args[0] as MotionEvent
                    val host = (p.thisObject as View).context.activityOwner() ?: return
                    if (event.actionMasked != MotionEvent.ACTION_DOWN && fullscreenTouches[host] == event.downTime) {
                        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
                            fullscreenTouches.remove(host)
                        p.setResult(true)
                    }
                }
            })
        }.onFailure { HookRuntime.log("[BiliCharm] LIVE_CLEAR_TOUCH_UNSUPPORTED: $it") }

        // The zoom widget's native click requests landscape AND updates room state/analytics.
        // Merely changing the enum leaves the activity orientation unchanged.
        HookRuntime.hookMethod(zoomFactory, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (!zoomWidget.isInstance(p.thisObject)) return
                val button = p.getResult() as? View ?: return
                val host = button.context.activityOwner() ?: return
                nativeFullscreenButtons[host] = WeakReference(button)
            }
        })
        // Use the same LiveData as the native LiveLockWidget, including hidden controls.
        HookRuntime.hookMethod(lockFactory, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (!lockWidget.isInstance(p.thisObject)) return
                val button = p.getResult() as? View ?: return
                val host = button.context.activityOwner() ?: return
                lockModels[host] = WeakReference(p.thisObject!!)
            }
        })

        // Do not intercept arbitrary RecyclerViews: only the room-switch pager subclass.
        for (name in arrayOf("onInterceptTouchEvent", "onTouchEvent")) {
            HookRuntime.hookMethod(recycler.getDeclaredMethod(name, MotionEvent::class.java), object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val config = settings.get()
                    if (LiveGesturePolicy.blockRoomSwipe(config)) {
                        p.setResult(false)
                        FeatureProbe.SWIPE.applied()
                    } else if (config.b("LIVE_TABLET_LEVELS") &&
                        LivePlayerLevelHook.reservesMove(p.thisObject as View, p.args[0] as MotionEvent)) {
                        p.setResult(false)
                    }
                }
            })
        }
        HookRuntime.hookMethod(touch, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val view = p.thisObject as View
                val event = p.args[0] as MotionEvent
                try {
                    val config = settings.get()
                    val levels = config.b("LIVE_TABLET_LEVELS")
                    val fullscreen = config.b("FULLSCREEN_GESTURE")
                    if (!levels || event.actionMasked != MotionEvent.ACTION_MOVE) {
                        if (LivePlayerLevelHook.finish(view) && event.actionMasked != MotionEvent.ACTION_DOWN) {
                            gestures.remove(view)
                            p.setResult(true)
                            return
                        }
                    }
                    if (!levels && !fullscreen) { gestures.remove(view); return }
                    if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        gestures.remove(view)?.let {
                            trace(it.swipe.diagnostic())
                            if (it.swipe.end().consume) p.setResult(true)
                        }
                        return
                    }
                    if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                        if (gestures[view]?.swipe?.cancelPointers()?.consume == true) p.setResult(true)
                        return
                    }
                    val state = model.get(view) ?: return
                    val native = getBridge.invoke(view) ?: return
                    val activity = view.context.activityOwner() ?: return
                    val mode = (getMode.invoke(state) as? Enum<*>)?.name.orEmpty()
                    val room = (getRoom.invoke(state) as Number).toLong()
                    val width = getWidth.invoke(native) as Int
                    val height = getHeight.invoke(native) as Int
                    // The native player container fills the whole room, including chat. Its actual
                    // video/gesture viewport is fl_play_controller, also used by native controls.
                    val bounds = viewport(view) ?: return
                    val active = !locked(activity) && !transitions.containsKey(activity) && view.isShown && view.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed &&
                        !activity.isInPictureInPictureMode && activity.javaClass.name == "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3" &&
                        (android.os.Build.VERSION.SDK_INT < 30 || view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) != true)
                    if (levels) {
                        val screen = view.resources.configuration
                        val eligible = active && LiveGesturePolicy.manualLevels(screen.smallestScreenWidthDp,
                            screen.orientation == Configuration.ORIENTATION_PORTRAIT, mode, bounds.width(), bounds.height())
                        val consumed = LivePlayerLevelHook.touch(view, event, bounds, room,
                            eligible && living.invoke(state) as Boolean) {
                            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                            try { HookRuntime.invokeOriginalMethod(touch, view, arrayOf(cancel)) } finally { cancel.recycle() }
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (consumed) {
                            gestures.remove(view)
                            p.setResult(true)
                            return
                        }
                    }
                    if (!fullscreen) return
                    val allowed = LiveGesturePolicy.allowed(config, width, height, mode, living.invoke(state) as Boolean, active, bounds.width(), bounds.height())
                    val full = mode == "LANDSCAPE"
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        fullscreenTouches.remove(activity)
                        val swipe = FullscreenSwipe()
                        gestures[view] = Gesture(swipe, room)
                        swipe.down(event.rawX - bounds.left, event.rawY - bounds.top, bounds.width().toFloat(), bounds.height().toFloat(), view.resources.displayMetrics.density,
                            full, config.b("FULLSCREEN_GESTURE_REVERSE"), allowed && event.pointerCount == 1)
                        trace("down mode=$mode video=${width}x$height viewport=${bounds.width()}x${bounds.height()} allowed=$allowed locked=${locked(activity)}")
                        return
                    }
                    if (event.actionMasked != MotionEvent.ACTION_MOVE) return
                    val pending = gestures[view] ?: return
                    val decision = pending.swipe.move(event.rawX - bounds.left, event.rawY - bounds.top, event.pointerCount,
                        allowed && pending.room == room, full)
                    if (decision.cancelNative) {
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        try { HookRuntime.invokeOriginalMethod(touch, view, arrayOf(cancel)) } finally { cancel.recycle() }
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (decision.consume) p.setResult(true)
                    if (decision.target >= 0) {
                        trace(pending.swipe.diagnostic())
                        if (transitions.containsKey(activity)) return
                        val downTime = event.downTime
                        val token = Any()
                        transitions[activity] = token
                        main.post {
                            var requested = false
                            try {
                                val latest = settings.get()
                                val currentMode = (getMode.invoke(state) as Enum<*>).name
                                val currentBounds = viewport(view) ?: return@post
                                val valid = LiveGesturePolicy.allowed(latest, getWidth.invoke(native) as Int,
                                    getHeight.invoke(native) as Int, currentMode, living.invoke(state) as Boolean,
                                    !locked(activity) && view.isAttachedToWindow && view.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed, currentBounds.width(), currentBounds.height())
                                if (valid && (getRoom.invoke(state) as Number).toLong() == pending.room && (currentMode == "LANDSCAPE") == full) {
                                    if (view.resources.configuration.smallestScreenWidthDp >= 600)
                                        fullscreenTouches[activity] = downTime
                                    if (decision.target == 1) {
                                        val button = nativeFullscreenButtons[activity]?.get()
                                        if (button?.isAttachedToWindow == true && button.isEnabled) requested = button.performClick()
                                        else trace("native-fullscreen-button-unavailable")
                                    } else { activity.onBackPressed(); requested = true }
                                }
                                if (requested) {
                                    trace("request target=${decision.target} during-move pili room=${pending.room}")
                                    awaitLayout(activity, token, decision.target, android.os.SystemClock.uptimeMillis(), 0) {
                                        if ((getRoom.invoke(state) as Number).toLong() != pending.room) null
                                        else (getMode.invoke(state) as Enum<*>).name
                                    }
                                }
                            } catch (e: Throwable) { requested = false; failure(e) }
                            finally {
                                if (!requested) {
                                    transitions.remove(activity)
                                    fullscreenTouches.remove(activity)
                                }
                            }
                        }
                    }
                } catch (e: Throwable) { gestures.remove(view); failure(e) }
            }
        })
        HookRuntime.log("[BiliCharm] LIVE_GESTURE_READY zoom=${zoomWidget.name} lock=${lockWidget.name} pager=${recycler.name}")
    }

    private fun awaitLayout(activity: Activity, token: Any, target: Int, started: Long, stable: Int,
                            mode: () -> String?) {
        main.postDelayed({
            if (transitions[activity] !== token) return@postDelayed
            val current = runCatching { mode() }.getOrNull()
            if (activity.isFinishing || activity.isDestroyed || current == null) {
                transitions.remove(activity)
                return@postDelayed
            }
            val decor = activity.window.decorView
            // Chat and overlay updates can keep requesting layout after rotation.
            // Confirm the room mode and measured window shape over successive frames.
            val settled = decor.isLaidOut && decor.width > 0 && decor.height > 0 &&
                if (target == 1) current == "LANDSCAPE" && decor.width > decor.height
                else current != "LANDSCAPE" && decor.height > decor.width
            val count = if (settled) stable + 1 else 0
            if (count >= 3 || android.os.SystemClock.uptimeMillis() - started >= 1600L) {
                transitions.remove(activity)
                if (count >= 3) FeatureProbe.LIVE_GESTURE.applied()
                trace("transition target=$target settled=$settled mode=$current size=${decor.width}x${decor.height}")
            } else awaitLayout(activity, token, target, started, count, mode)
        }, 80L)
    }

    private fun failure(e: Throwable) {
        if (!failureLogged) { failureLogged = true; HookRuntime.log("[BiliCharm] LIVE_GESTURE_BYPASS: $e") }
    }
    private fun trace(value: String) {
        lastTrace = value
        android.util.Log.i("BiliCharmLiveGesture", value)
        HookRuntime.log("[BiliCharm] LIVE_GESTURE_TRACE $value")
    }

    companion object { @Volatile var lastTrace: String = "not-started" }
}
