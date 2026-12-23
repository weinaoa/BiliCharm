/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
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
    private val report = panelAction(dex).getMethodInstance(dex.loader)
    private val service = report.declaringClass
    private val playerType = report.parameterTypes.single()
    private val begin = dex.method("story slide lock UI") {
        searchPackages("com.bilibili.video.story.action.longpress")
        matcher {
            declaredClass("com.bilibili.video.story.action.longpress.LongPressSlideLockUiController")
            paramTypes(playerType.name, "float", "boolean")
            returnType("void")
        }
    }.getMethodInstance(dex.loader)
    private val controller = begin.declaringClass
    private val dispatch = dex.method("story gesture motion dispatch") {
        searchPackages("com.bilibili.video.story.gesture")
        matcher {
            paramTypes("android.view.MotionEvent")
            returnType("boolean")
            usingStrings("mGestureDetector")
        }
    }.getMethodInstance(dex.loader)
    // The container moved from the service to StoryAbsController in newer hosts.
    private val containerOwner = if (service.declaredFields.any { it.type == ViewGroup::class.java }) null
    else service.declaredFields.single {
        it.type.name == "com.bilibili.video.story.action.StoryAbsController"
    }.apply { isAccessible = true }
    private val view = (containerOwner?.type ?: service).declaredFields.single {
        it.type == ViewGroup::class.java
    }.apply { isAccessible = true }
    private val controllerOf = service.declaredMethods.single {
        it.parameterCount == 0 && it.returnType.isInterface && it.returnType.isAssignableFrom(controller)
    }.apply { isAccessible = true }

    // The native slide-lock controller brackets its widget with this callback.
    // Resolve the host Kotlin interface, which has a different class loader.
    private val pressMode = controller.declaredFields.single { field ->
        field.type.name == "kotlin.jvm.functions.Function1" &&
            (field.genericType as? ParameterizedType)?.actualTypeArguments?.map { (it as? Class<*>)?.name } ==
            listOf("java.lang.Boolean", "kotlin.Unit")
    }.apply { isAccessible = true }
    private val changeMode = pressMode.type.getMethod("invoke", Any::class.java)

    private val getSpeed = playerType.getMethod("getPlaySpeed")
    private val setSpeed = playerType.getMethod("setPlaySpeed", Float::class.javaPrimitiveType)
    private data class Press(val host: Any, val event: MotionEvent)
    private val pending = ThreadLocal<Press>()
    private var current: Session? = null

    private fun attach() {
        val listeners = service.declaredFields.map { it.type }.filter { type ->
            type.declaredFields.any { it.type == service }
        }
        fun listener(label: String, parameter: String?, result: String, entryName: String? = null): Method =
            listeners.distinct().mapNotNull { type ->
                dex.optionalMethod("$label ${type.name} $parameter") {
                    matcher {
                        declaredClass(type)
                        entryName?.let { name(it) }
                        if (parameter == null) paramCount(0) else paramTypes(parameter)
                        returnType(result)
                    }
                }?.takeIf { entry ->
                    (parameter != null || entry.invokes.any { it.name == "setPlaySpeed" }) &&
                        entry.usingFields.any { it.field.className == entry.className && it.field.typeName == service.name }
                }
            }.single().getMethodInstance(dex.loader)
        val press = listener("story long-press callback", "android.view.MotionEvent", "boolean", "onLongPress")
        val bundle = "tv.danmaku.biliplayerv2.PlayerSharingBundle"
        val reset = listener("story player reset callback", bundle.takeIf {
            listeners.any { type -> type.declaredMethods.any { it.parameterTypes.singleOrNull()?.name == bundle } }
        }, "void")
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
                if (!settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")) { session.close(); return }
                val event = param.args[0] as? MotionEvent ?: return
                if (!session.state.holding || event.downTime != session.downTime) return
                if (session.handleTouch(event)) param.setResult(true)
            }
        })
        // A second pointer may belong to another view in this window.
        HookRuntime.hookMethod(Activity::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java), object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val session = current ?: return
                val event = param.args[0] as MotionEvent
                if (session.state.holding && session.endedAtWindow(event) &&
                    (param.thisObject as Activity).window.decorView === session.root.get()?.rootView) session.release(false)
            }
        })
        // Let Story choose between the panel and speed. Only replace the synchronous
        // slide-lock start belonging to this listener, using the actual player and rate.
        HookRuntime.hookMethod(begin, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val (host, event) = pending.get() ?: return
                val ui = param.thisObject ?: return
                if (controllerOf.invoke(host) !== ui) return
                val player = param.args[0] ?: return
                val parent = view.get(containerOwner?.get(host) ?: host) as? ViewGroup ?: return
                if (!parent.isAttachedToWindow || !parent.hasWindowFocus()) return
                val windowRoot = parent.rootView as? ViewGroup ?: return
                val config = settings.get()
                val speed = if (config.b("PLAYER_LONG_PRESS_SPEED")) config.n("PLAYER_LONG_PRESS_SPEED_VALUE") / 100f
                    else param.args[1] as Float
                if (!speed.isFinite() || speed <= 0f) return
                val previous = current
                val session = if (previous?.host === host && previous.player === player && previous.ui === ui && previous.controls.get() === parent) previous
                    else {
                        previous?.close()
                        Session(host, ui, player, parent, windowRoot).also { current = it }
                    }
                try {
                    session.start(event, speed, parent)
                    param.setResult(null)
                } catch (error: Exception) {
                    session.close()
                    throw error
                }
            }
        })
        HookRuntime.hookMethod(press, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")) return
                val event = param.args[0] as? MotionEvent ?: return
                if (event.pointerCount == 1) pending.set(Press(pressOwner.get(param.thisObject) ?: return, event))
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                pending.remove()
            }
        })
    }

    private inner class Session(val host: Any, val ui: Any, val player: Any, parent: ViewGroup, windowRoot: ViewGroup) :
        PlayerSpeedLockFeedback(), View.OnAttachStateChangeListener {
        // Story controls can be just the author row. Keep touch and detach handling
        // there, but position feedback against the full Story window.
        override val story = true
        val controls = WeakReference(parent)
        private var activeMode: Any? = null

        private fun restoreControls() {
            val callback = activeMode ?: return
            activeMode = null
            changeMode.invoke(callback, false)
        }

        private var original = 1f
        private var beforeHold = 1f
        private var applied: Float? = null

        init {
            root = WeakReference(windowRoot)
            parent.addOnAttachStateChangeListener(this)
        }

        private fun read() = getSpeed.invoke(player) as Float
        private fun ownsSpeed() = applied?.let { abs(read() - it) < .001f } == true

        fun start(event: MotionEvent, speed: Float, parent: ViewGroup) {
            if (state.holding) release(false)
            val callback = checkNotNull(pressMode.get(ui))
            activeMode = callback
            changeMode.invoke(callback, true)
            beforeHold = read()
            if (!ownsSpeed()) state.reset()
            if (state.lockedSpeed == null) original = beforeHold
            state.start(event.rawX, event.rawY, parent.resources.displayMetrics.density, speed)
            trackPress(event)
            setSpeed.invoke(player, state.speed)
            applied = state.speed
            parent.requestDisallowInterceptTouchEvent(true)
            show(state.hint())
            parent.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }

        fun handleTouch(event: MotionEvent): Boolean {
            // Story can receive both pointers in one stream. Indices may change
            // when a finger lifts, so resolve the original long press on every sample.
            val index = event.findPointerIndex(pointerId)
            val action = storyHoldAction(event.actionMasked, index, event.actionIndex)
            when (action) {
                StoryHoldAction.PASS -> return false
                StoryHoldAction.CANCEL -> { release(false); return false }
                StoryHoldAction.MOVE, StoryHoldAction.RELEASE -> {
                    val x = if (Build.VERSION.SDK_INT >= 29) event.getRawX(index)
                        else event.rawX + (event.getX(index) - event.x)
                    val y = if (Build.VERSION.SDK_INT >= 29) event.getRawY(index)
                        else event.rawY + (event.getY(index) - event.y)
                    state.move(x, y)
                    if (action == StoryHoldAction.RELEASE) {
                        release(true)
                        return false
                    }
                    show(state.hint())
                    return true
                }
            }
        }

        fun release(commit: Boolean) {
            if (!state.holding) return
            try {
                if (!ownsSpeed()) { state.reset(); hide(); applied = null; return }
                val target = if (commit) state.target() else null
                val speed = target ?: beforeHold
                if (speed != applied) setSpeed.invoke(player, speed)
                val success = target != null && abs(read() - speed) < .001f
                if (target != null) FeatureProbe.STORY.speedResult(success, state.lockedSpeed != null)
                finish(success)
                applied = state.lockedSpeed
            } finally {
                controls.get()?.requestDisallowInterceptTouchEvent(false)
                restoreControls()
            }
        }

        fun close() {
            if (current === this) current = null
            try {
                if (ownsSpeed()) setSpeed.invoke(player, original)
            } finally {
                if (state.holding) controls.get()?.requestDisallowInterceptTouchEvent(false)
                applied = null
                state.reset()
                hide()
                controls.get()?.removeOnAttachStateChangeListener(this)
                restoreControls()
            }
        }

        override fun onViewAttachedToWindow(view: View) {}
        override fun onViewDetachedFromWindow(view: View) = close()
    }

    companion object {
        fun install(dex: HostDex, settings: Supplier<Config>): StorySpeedLock {
            val lock = StorySpeedLock(dex, settings)
            lock.attach()
            HookRuntime.log("STORY_SPEED_LOCK_READY DexKit listeners and gesture dispatch")
            return lock
        }

        private fun panelAction(dex: HostDex) = dex.method("story long-press player") {
            searchPackages("com.bilibili.video.story.action")
            matcher {
                declaredClass("com.bilibili.video.story.action.StoryLongPressService")
                paramCount(1)
                returnType("void")
                usingStrings("long_press")
            }
        }

        fun installMenu(dex: HostDex, settings: Supplier<Config>, lock: StorySpeedLock?) {
            // Stop only the service's long_press action, before it calls the shared More panel.
            val panel = panelAction(dex)
            val player = panel.paramTypeNames.single()
            val decision = dex.method("story menu dispatch") {
                matcher {
                    declaredClass(panel.className)
                    addInvoke { declaredClass("android.view.MotionEvent"); name("getY"); paramCount(0) }
                    addInvoke { declaredClass(panel.className); name(panel.name); paramTypes(player); returnType("void") }
                }
            }
            // Older services receive the player as a second argument. Newer ones look it up.
            val motion = "android.view.MotionEvent"
            check(decision.paramTypeNames == listOf(motion) && decision.returnTypeName == "boolean" ||
                decision.paramTypeNames == listOf(motion, player) && decision.returnTypeName == "void")
            val rate = decision.invokes.distinctBy { it.descriptor }.single {
                it.className == panel.className && it.descriptor != panel.descriptor &&
                    it.paramTypeNames == listOf(player) && it.returnTypeName == "void"
            }
            check(rate.invokes.any { it.name == "getState" && it.paramCount == 0 && it.returnTypeName == "int" })
            check(rate.invokes.any { it.paramTypeNames == listOf(player, "float", "boolean") && it.returnTypeName == "void" })
            val speed = rate.getMethodInstance(dex.loader).apply { isAccessible = true }
            val menu = panel.getMethodInstance(dex.loader)
            check(!java.lang.reflect.Modifier.isStatic(menu.modifiers) && !java.lang.reflect.Modifier.isStatic(speed.modifiers))
            HookRuntime.hookMethod(menu, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val host = param.thisObject ?: return
                    val currentHold = lock?.pending?.get()?.host === host
                    when (PlayerSpeedPolicy.storyMenuAction(settings.get(), currentHold)) {
                        PlayerSpeedPolicy.StoryMenuAction.NATIVE -> return
                        PlayerSpeedPolicy.StoryMenuAction.BLOCK -> Unit
                        // Re-enter the same speed path as the lower half, within the original hold.
                        PlayerSpeedPolicy.StoryMenuAction.SPEED -> speed.invoke(host, param.args[0])
                    }
                    param.setResult(null)
                    FeatureProbe.STORY_MENU.applied()
                }
            })
            HookRuntime.log("STORY_MENU_READY")
        }
    }
}
