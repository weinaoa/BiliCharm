/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.function.Supplier
import kotlin.math.abs

/** Keep the native temporary-speed coroutine and its cleanup intact. Only a
 * completed drag writes the player's base speed; no global/default speed is saved. */
internal class PlayerSpeedLockHook(loader: ClassLoader, manager: Class<*>, private val settings: Supplier<Config>) {
    private val sessions = WeakHashMap<Any, Session>()
    private val setBase = manager.declaredMethods.singleOrNull { !Modifier.isStatic(it.modifiers) &&
        it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(Float::class.javaPrimitiveType)) }
        ?.apply { isAccessible = true }
    private val gesture = Class.forName("com.bilibili.playerbizcommon.gesture.GestureService", false, loader)
    private val getLayer = gesture.getMethod("getGestureLayer")
    private val getView = Class.forName("tv.danmaku.biliplayerv2.panel.IPlayerLayer", false, loader).getMethod("getView")
    private val temporary = manager.declaredFields.filter { !Modifier.isStatic(it.modifiers) &&
        it.type.name == "kotlinx.coroutines.flow.MutableStateFlow" }.onEach { it.isAccessible = true }
    private var writing = false

    init {
        // 9.19 inlines the obfuscated detector into this named entry point.
        HookRuntime.hookMethod(gesture.getMethod("dispatchTouchEvent", MotionEvent::class.java), object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val owner = param.thisObject ?: return
                val event = param.args[0] as MotionEvent
                val session = sessions[owner]
                if (!enabled()) {
                    session?.let { restoreBase(it); it.close() }
                    sessions.remove(owner)
                    return
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val current = session ?: Session().also { sessions[owner] = it }
                    current.state.finish(false)
                    current.hide()
                    current.downX = event.x; current.downY = event.y
                    current.trackPress(event)
                    current.touching = event.pointerCount == 1
                    return
                }
                if (session == null) return
                if (event.actionMasked == MotionEvent.ACTION_UP) session.touching = false
                if (event.pointerCount != 1 || event.actionMasked == MotionEvent.ACTION_CANCEL ||
                    event.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                    session.touching = false
                    session.state.finish(false)
                    session.hide()
                    return // Native receives cancellation/multitouch and releases its job.
                }
                if (!session.state.holding) return
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        session.state.move(event.x, event.y)
                        session.show(session.state.hint())
                        // Leave UP/CANCEL to native. A hold drag must not seek,
                        // change brightness/volume, or trigger another player gesture.
                        param.setResult(true)
                    }
                    MotionEvent.ACTION_UP -> {
                        session.touching = false
                        session.state.move(event.x, event.y)
                        val target = session.state.target()
                        val instance = session.manager.get()
                        val success = target != null && instance != null && runCatching {
                            writing = true
                            try { writeBase(instance, target) } finally { writing = false }
                            baseSpeed(instance)?.let { abs(it - target) < .001f } == true
                        }.getOrElse { DiagnosticLogs.error("PLAYER_LOCK_ERROR", it); false }
                        if (target != null) FeatureProbe.LOCK.speedResult(success, session.state.lockedSpeed != null)
                        session.finish(success)
                        if (success) DiagnosticLogs.record("PLAYER_LOCK_COMMIT", "base=$target")
                    }
                }
            }
        })
        // Only clean up a release intercepted by a parent. The player service
        // handles its own pinch gestures; a second target can scroll independently.
        HookRuntime.hookMethod(android.app.Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java), object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val event = param.args[0] as MotionEvent
                if (event.actionMasked != MotionEvent.ACTION_CANCEL && event.actionMasked != MotionEvent.ACTION_UP &&
                    event.actionMasked != MotionEvent.ACTION_POINTER_UP) return
                val window = (param.thisObject as android.app.Activity).window
                sessions.values.filter { it.touching && it.endedAtWindow(event) &&
                    it.root.get()?.rootView === window.decorView }.forEach {
                    it.touching = false
                    it.state.finish(false)
                    it.hide()
                    DiagnosticLogs.record("PLAYER_LOCK_CANCEL", "window cancellation pointers=${event.pointerCount}")
                }
            }
        })
        // Native menu changes always win over our session's lock.
        setBase?.let { setter -> HookRuntime.hookMethod(setter, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (writing || param.hasThrowable()) return
                sessions.values.filter { it.manager.get() === param.thisObject }.forEach { it.close() }
            }
        }) }
        for (name in listOf("onStop", "onPlayerReset")) {
            val method = gesture.declaredMethods.singleOrNull { it.name == name && it.parameterCount == 0 } ?: continue
            HookRuntime.hookMethod(method, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val session = sessions.remove(param.thisObject) ?: return
                    // Scope a lock to this player/video. Do not carry it into a new video.
                    restoreBase(session)
                    session.close()
                }
            })
        }
        HookRuntime.log("PLAYER_LOCK_READY native gesture and base speed")
    }

    private fun enabled() = settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")

    private fun restoreBase(session: Session) {
        val locked = session.state.lockedSpeed ?: return
        session.manager.get()?.let { instance ->
            // A manual menu change takes priority, including on newer clients
            // which write the base flow directly instead of exposing a setter.
            if (baseSpeed(instance)?.let { abs(it-locked) < .001f } != true) return
            writing = true
            try { writeBase(instance, session.baseBeforeLock) } finally { writing = false }
        }
    }

    private fun writeBase(instance: Any, speed: Float) {
        if (setBase != null) { setBase.invoke(instance, speed); return }
        // 9.19 removed the setter. Its base MutableStateFlow remains the source
        // combined with temporary speed by composedPlaySpeedFlow (as in 8.95).
        val flow = baseFields[instance]?.get(instance) ?: error("Native base speed flow unavailable")
        flow.javaClass.getMethod("setValue", Any::class.java).apply { isAccessible = true }.invoke(flow, speed)
    }

    /** The continuation owns the exact TripleSpeedService which owns this gesture
     * service. Never attach a speed manager to whichever activity was most recent. */
    fun temporaryStarted(instance: Any, requested: Float, continuation: Any?): Float {
        if (!enabled() || Looper.myLooper() != Looper.getMainLooper() || continuation == null) return requested
        return runCatching {
            val service = continuation.javaClass.declaredFields.singleOrNull { capture ->
                // The service itself is obfuscated to player.b in 9.19; its
                // named IGestureService field still establishes exact ownership.
                capture.type.name.startsWith("com.bilibili.ship.theseus.") &&
                    capture.type.declaredFields.any { it.type.name == "com.bilibili.playerbizcommon.gesture.IGestureService" }
            }?.apply { isAccessible = true }?.get(continuation) ?: return requested
            val owner = service.javaClass.declaredFields.singleOrNull {
                it.type.name == "com.bilibili.playerbizcommon.gesture.IGestureService"
            }?.apply { isAccessible = true }?.get(service) ?: return requested
            val session = sessions[owner] ?: run {
                DiagnosticLogs.record("PLAYER_LOCK_BYPASS", "no current gesture stream")
                return requested
            }
            if (!session.touching) return requested
            val layer = getLayer.invoke(owner)?.let { getView.invoke(it) } as? View ?: return requested
            // The native gesture surface is a leaf View on 8.95, rather than a
            // ViewGroup. Its parent owns the non-interactive status overlay.
            val view = layer.parent as? ViewGroup ?: return requested
            if (!view.isAttachedToWindow || !view.hasWindowFocus()) return requested
            if (session.manager.get() !== instance) session.close()
            session.manager = WeakReference(instance)
            session.root = WeakReference(view)
            val base = baseSpeed(instance) ?: return requested
            if (session.state.lockedSpeed?.let { abs(it - base) > .001f } == true) session.state.reset()
            if (session.state.lockedSpeed == null) session.baseBeforeLock = base
            session.state.start(session.downX, session.downY, view.resources.displayMetrics.density, requested)
            session.show(session.state.hint())
            DiagnosticLogs.record("PLAYER_LOCK_HOLD", "speed=${session.state.speed} locked=${session.state.lockedSpeed != null}")
            session.state.speed
        }.getOrElse { DiagnosticLogs.error("PLAYER_LOCK_ERROR", it); requested }
    }

    private fun baseSpeed(instance: Any): Float? {
        // The base flow is the non-null flow; the temporary flow may be non-null
        // during a hold, so cache their identity from construction in PlayerSpeedHook.
        val field = baseFields[instance] ?: return null
        val flow = field.get(instance) ?: return null
        return (flow.javaClass.getMethod("getValue").apply { isAccessible = true }.invoke(flow) as? Number)?.toFloat()
    }

    private val baseFields = WeakHashMap<Any, java.lang.reflect.Field>()
    fun managerCreated(instance: Any) {
        temporary.singleOrNull { field ->
            val flow = field.get(instance)
            flow != null && flow.javaClass.getMethod("getValue").apply { isAccessible = true }.invoke(flow) is Number
        }?.let { baseFields[instance] = it }
    }

    fun ownsTip(): Boolean = enabled() && sessions.values.any { it.state.holding }

    fun captureTipStyle(root: View) {
        val label = SpeedWidgets.caption(root, PlayerSpeedPolicy::isPlaybackTip) ?: return
        val style = SpeedWidgets.ancestors(label, root).firstNotNullOfOrNull { it.background?.constantState } ?: return
        PlayerSpeedLockFeedback.nativeTipBackground = style
        sessions.values.forEach { it.applyNativeBackground() }
    }

    private class Session : PlayerSpeedLockFeedback() {
        var manager = WeakReference<Any>(null)
        var baseBeforeLock = 1f
        var downX = 0f
        var downY = 0f
        var touching = false
        override fun onTipDetached() { state.finish(false); touching = false }
        fun close() { hide(); state.reset() }
    }
}
