/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.ParameterizedType
import java.util.function.Supplier
import kotlin.math.abs

/** Only an accepted Story hold is replaced. Normal paging still goes through StoryGestureService. */
internal class StorySpeedLock private constructor(private val dex: HostDex, private val settings: Supplier<Config>) {
    private val report = dex.method("story long-press player") {
        searchPackages("com.bilibili.video.story.action")
        matcher {
            declaredClass("com.bilibili.video.story.action.StoryLongPressService")
            paramCount(1)
            returnType("void")
            usingStrings("long_press")
        }
    }.getMethodInstance(dex.loader)
    private val service = report.declaringClass
    private val playerType = report.parameterTypes.single()
    private val controller = dex.method("story slide lock UI") {
        searchPackages("com.bilibili.video.story.action.longpress")
        matcher {
            declaredClass("com.bilibili.video.story.action.longpress.LongPressSlideLockUiController")
            paramTypes(playerType.name, "float", "boolean")
            returnType("void")
        }
    }.getMethodInstance(dex.loader).declaringClass
    private val dispatch = dex.method("story gesture motion dispatch") {
        searchPackages("com.bilibili.video.story.gesture")
        matcher {
            declaredClass("com.bilibili.video.story.gesture.StoryGestureService")
            paramTypes("android.view.MotionEvent")
            returnType("boolean")
            usingStrings("mGestureDetector")
        }
    }.getMethodInstance(dex.loader)
    private val gesture = dispatch.declaringClass
    private val view = service.declaredFields.single { it.type == ViewGroup::class.java }.apply { isAccessible = true }
    private val controllerOf = service.declaredMethods.single {
        it.parameterCount == 0 && it.returnType.isInterface && it.returnType.isAssignableFrom(controller)
    }.apply { isAccessible = true }

    private val getSpeed = playerType.getMethod("getPlaySpeed")
    private val setSpeed = playerType.getMethod("setPlaySpeed", Float::class.javaPrimitiveType)
    private val getState = playerType.getMethod("getState")
    private val nativeSpeed = dex.method("story native hold speed") {
        matcher { declaredClass(service); paramCount(0); returnType("float") }
    }.getMethodInstance(dex.loader).apply { isAccessible = true }

    // The service captures several Function0 fields. Bind by their declared result types.
    private fun provider(type: Class<*>) = service.declaredFields.single {
        it.type.name == "kotlin.jvm.functions.Function0" &&
            (it.genericType as? ParameterizedType)?.actualTypeArguments?.singleOrNull() == type
    }.apply { isAccessible = true }
    private val playerOf = provider(playerType)
    private val gestureOf = provider(gesture)
    private val invoke = playerOf.type.getMethod("invoke")
    private var current: Session? = null

    private fun attach() {
        val listeners = service.declaredFields.map { it.type }.filter { type ->
            type.declaredFields.any { it.type == service }
        }
        fun listener(label: String, parameter: String, result: String, entryName: String? = null): Method =
            listeners.distinct().mapNotNull { type ->
                dex.optionalMethod(label) {
                    matcher {
                        declaredClass(type)
                        entryName?.let { name(it) }
                        paramTypes(parameter)
                        returnType(result)
                    }
                }?.takeIf { entry ->
                    entry.usingFields.any { it.field.className == entry.className && it.field.typeName == service.name }
                }
            }.single().getMethodInstance(dex.loader)
        val press = listener("story long-press callback", "android.view.MotionEvent", "boolean", "onLongPress")
        val reset = listener("story player reset callback", "tv.danmaku.biliplayerv2.PlayerSharingBundle", "void")
        fun owner(listener: Class<*>) = listener.declaredFields.single { it.type == service }.apply { isAccessible = true }
        val pressOwner = owner(press.declaringClass)
        val resetOwner = owner(reset.declaringClass)
        val stop = dex.method("story slide lock stop") {
            matcher { declaredClass(controller); name("onStop"); paramCount(0); returnType("void") }
        }.getMethodInstance(dex.loader)

        HookRuntime.hookMethod(reset, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                current?.let { if (it.host === resetOwner.get(param.thisObject)) it.close() }
            }
        })
        HookRuntime.hookMethod(stop, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                current?.let { if (it.ui === param.thisObject) it.close() }
            }
        })
        HookRuntime.hookMethod(dispatch, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val session = current ?: return
                if (session.gestures !== param.thisObject) return
                if (!settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")) { session.close(); return }
                val event = param.args[0] as? MotionEvent ?: return
                if (!session.state.holding || event.downTime != session.downTime) return
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        if (event.pointerCount == 1) {
                            session.move(event)
                            param.setResult(true)
                        } else session.release(false)
                    }
                    MotionEvent.ACTION_UP -> { session.move(event); session.release(true) }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> session.release(false)
                }
            }
        })
        // Some parents intercept multi-touch before forwarding a final UP to Story.
        HookRuntime.hookMethod(Activity::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java), object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val session = current ?: return
                val event = param.args[0] as MotionEvent
                if (session.state.holding && event.downTime == session.downTime &&
                    (event.pointerCount > 1 || event.actionMasked == MotionEvent.ACTION_CANCEL) &&
                    (param.thisObject as Activity).window.decorView === session.root.get()?.rootView) session.release(false)
            }
        })
        // Install the entry last so cleanup is available before the first owned press.
        HookRuntime.hookMethod(press, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")) return
                val event = param.args[0] as? MotionEvent ?: return
                if (event.pointerCount != 1) return
                val host = pressOwner.get(param.thisObject)
                val ui = controllerOf.invoke(host)
                if (!controller.isInstance(ui)) return
                val player = invoke.invoke(playerOf.get(host)) ?: return
                if (getState.invoke(player) != 4) return // Story accepts speed holds only while playing.
                val gestures = invoke.invoke(gestureOf.get(host)) ?: return
                val parent = view.get(host) as ViewGroup
                if (!parent.isAttachedToWindow || !parent.hasWindowFocus()) return
                val config = settings.get()
                val speed = if (config.b("PLAYER_LONG_PRESS_SPEED")) config.n("PLAYER_LONG_PRESS_SPEED_VALUE") / 100f
                    else nativeSpeed.invoke(host) as Float
                if (!speed.isFinite() || speed <= 0f) return
                val previous = current
                val session = if (previous?.host === host && previous.player === player && previous.gestures === gestures) previous
                    else {
                        previous?.close()
                        Session(host, ui, player, gestures, parent).also { current = it }
                    }
                try {
                    session.start(event, speed, parent)
                    param.setResult(true)
                } catch (error: Exception) {
                    session.close()
                    throw error
                }
            }
        })
    }

    private inner class Session(val host: Any, val ui: Any, val player: Any, val gestures: Any, parent: ViewGroup) :
        PlayerSpeedLockFeedback(), View.OnAttachStateChangeListener {
        var downTime = 0L
        private var original = 1f
        private var beforeHold = 1f
        private var applied: Float? = null

        init {
            root = WeakReference(parent)
            parent.addOnAttachStateChangeListener(this)
        }

        private fun read() = getSpeed.invoke(player) as Float
        private fun ownsSpeed() = applied?.let { abs(read() - it) < .001f } == true

        fun start(event: MotionEvent, speed: Float, parent: ViewGroup) {
            if (state.holding) release(false)
            beforeHold = read()
            if (!ownsSpeed()) state.reset()
            if (state.lockedSpeed == null) original = beforeHold
            state.start(event.rawX, event.rawY, parent.resources.displayMetrics.density, speed)
            downTime = event.downTime
            setSpeed.invoke(player, state.speed)
            applied = state.speed
            parent.requestDisallowInterceptTouchEvent(true)
            show(state.hint())
        }

        fun move(event: MotionEvent) {
            state.move(event.rawX, event.rawY)
            show(state.hint())
        }

        fun release(commit: Boolean) {
            if (!state.holding) return
            try {
                if (!ownsSpeed()) { state.reset(); hide(); applied = null; return }
                val target = if (commit) state.target() else null
                val speed = target ?: beforeHold
                if (speed != applied) setSpeed.invoke(player, speed)
                finish(target != null && abs(read() - speed) < .001f)
                applied = state.lockedSpeed
            } finally {
                root.get()?.requestDisallowInterceptTouchEvent(false)
            }
        }

        fun close() {
            if (current === this) current = null
            try {
                if (ownsSpeed()) setSpeed.invoke(player, original)
            } finally {
                if (state.holding) root.get()?.requestDisallowInterceptTouchEvent(false)
                applied = null
                state.reset()
                hide()
                root.get()?.removeOnAttachStateChangeListener(this)
            }
        }

        override fun onViewAttachedToWindow(view: View) {}
        override fun onViewDetachedFromWindow(view: View) = close()
    }

    companion object {
        fun install(dex: HostDex, settings: Supplier<Config>) {
            StorySpeedLock(dex, settings).attach()
            HookRuntime.log("STORY_SPEED_LOCK_READY DexKit listeners and gesture dispatch")
        }
    }
}
