/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.res.Configuration
import android.os.Looper
import android.view.View
import android.graphics.Rect
import android.view.MotionEvent
import android.view.ViewConfiguration
import java.util.WeakHashMap
import io.github.libxposed.api.XposedInterface
import java.util.function.Consumer

/** Reuse the host controllers for portrait rooms and tablet layouts. */
internal object LivePlayerLevelHook {
    private var controllers: LevelControllers? = null
    private class Drag(val x: Float, val y: Float, val bounds: Rect, val kind: Int, val room: Long,
                       val downTime: Long) {
        var started = false
        var starting = false
    }
    private val drags = WeakHashMap<View, Drag>()

    // The live pager can intercept MOVE before the player receives enough motion to
    // recognize a vertical drag. Reserve only this pointer sequence in the same window.
    fun reservesMove(pager: View, event: MotionEvent): Boolean =
        event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == 1 &&
            drags.any { (player, drag) -> drag.downTime == event.downTime && player.rootView === pager.rootView }

    fun finish(view: View): Boolean {
        val drag = drags.remove(view) ?: return false
        if (drag.started) controllers?.stop?.invoke(view, drag.kind, 0f, false)
        return drag.started
    }

    fun touch(view: View, event: MotionEvent, bounds: Rect, room: Long, active: Boolean,
              cancelNative: () -> Unit): Boolean {
        val binding = controllers ?: return false
        val x = event.rawX - bounds.left
        val y = event.rawY - bounds.top
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val kind = LiveGesturePolicy.levelSide(x, y, bounds.width(), bounds.height())
            if (active && kind != 0 && event.pointerCount == 1) {
                drags[view] = Drag(x, y, bounds, kind, room, event.downTime)
            }
            return false
        }
        val drag = drags[view] ?: return false
        if (!active || event.pointerCount != 1 || event.actionMasked != MotionEvent.ACTION_MOVE ||
            drag.room != room || bounds != drag.bounds) {
            return finish(view)
        }
        val dy = drag.y - y
        if (!drag.started) {
            val dx = kotlin.math.abs(x - drag.x)
            val slop = ViewConfiguration.get(view.context).scaledTouchSlop
            if (maxOf(dx, kotlin.math.abs(dy)) < slop) return false
            if (kotlin.math.abs(dy) < 2 * dx) {
                finish(view)
                return false
            }
        }
        val controls = binding.controls.get(view) as? View ?: return finish(view)
        val delta = (dy / bounds.height()).coerceIn(-1f, 1f)
        if (!drag.started) {
            cancelNative()
            drag.starting = true
            try { binding.start.invoke(view, drag.kind) } finally { drag.starting = false }
            drag.started = true
        }
        binding.applyLevel(controls, drag.kind, delta)
        return true
    }

    fun install(dex: HostDex, settings: () -> Config) {
        val player = dex.loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.container.LiveRoomPlayerContainerView")
        val vm = dex.loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.LiveRoomPlayerViewModel")
        val model = player.declaredFields.single { it.type == vm }.apply { isAccessible = true }
        val getMode = vm.getMethod("getScreenMode")
        val modes = getMode.returnType.enumConstants ?: error("Missing screen modes")
        val half = modes.single { (it as Enum<*>).name == "HD_HALF_LAND" }
        val full = modes.single { (it as Enum<*>).name == "LANDSCAPE" }

        val start = dex.method("live player level start") {
            matcher { declaredClass(player); name("onScrollStart"); paramTypes("int"); returnType("void") }
        }
        val move = dex.method("live player level change") {
            matcher { declaredClass(player); name("onScroll"); paramTypes("int", "float", "int", "boolean"); returnType("void") }
        }
        fun modeField(callback: MethodRef, action: String) = callback.run {
            for (controller in listOf("BrightnessController", "VolumeController")) {
                check(invokes.any { it.className.endsWith(".$controller") && it.name == action })
            }
            usingFields.filter { it.usingType.isRead() }.map { it.field }
                .filter { it.className == player.name && it.typeName == getMode.returnType.name }
                .distinctBy { it.descriptor }.single().getFieldInstance(dex.loader)
        }
        val cached = modeField(start, "startChange").apply { isAccessible = true }
        check(cached == modeField(move, "change"))
        val change = move.getMethodInstance(dex.loader)
        val hook = object : MethodHook() {
            override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                val view = chain.thisObject as? View ?: return chain.proceed()
                val kind = chain.args.firstOrNull() as? Int ?: return chain.proceed()
                if (kind !in 5..6 || !settings().b("LIVE_TABLET_LEVELS") ||
                    Looper.myLooper() != Looper.getMainLooper() || !view.isShown || !view.hasWindowFocus())
                    return chain.proceed()
                val config = view.resources.configuration
                val mode = model.get(view)?.let { getMode.invoke(it) as? Enum<*> }?.name
                val previous = cached.get(view)
                val drag = drags[view]
                val manualStart = drag?.starting == true && drag.kind == kind && chain.executable != change
                val tablet = previous === half && LiveGesturePolicy.restoreTabletLevel(kind,
                    config.smallestScreenWidthDp, config.orientation == Configuration.ORIENTATION_LANDSCAPE, mode)
                if (!manualStart && !tablet) return chain.proceed()

                // Let native startChange capture the baseline. Keep the player model intact.
                cached.set(view, full)
                FeatureProbe.LEVELS.applied()
                return try {
                    chain.proceed()
                } finally {
                    if (cached.get(view) === full) cached.set(view, previous)
                }
            }
        }
        val first = HookRuntime.hookMethod(start.getMethodInstance(dex.loader), hook)
        try {
            HookRuntime.hookMethod(change, hook)
        } catch (failure: Throwable) {
            first.unhook()
            throw failure
        }
        controllers = runCatching { resolveControllers(dex, player, move, start) }
            .onFailure { HookRuntime.log("LIVE_LEVEL_CONTROLLERS_UNSUPPORTED: $it") }.getOrNull()
        HookRuntime.log("LIVE_PLAYER_LEVEL_READY controllers=${controllers != null}")
    }

    private class LevelControllers(val controls: java.lang.reflect.Field,
                              val start: java.lang.reflect.Method, val stop: java.lang.reflect.Method,
                              val applyLevel: (View, Int, Float) -> Unit)

    private fun resolveControllers(dex: HostDex, player: Class<*>, move: MethodRef, start: MethodRef): LevelControllers {
        val calls = move.invokes.distinctBy { it.descriptor }
        val fields = move.usingFields.filter { it.usingType.isRead() }.map { it.field }.distinctBy { it.descriptor }
        fun change(type: String) = calls.single {
            it.className.endsWith(".$type") && it.name == "change" &&
                it.paramTypeNames == listOf("float") && it.returnTypeName == "boolean"
        }.getMethodInstance(dex.loader).apply { isAccessible = true }
        val light = change("BrightnessController")
        val sound = change("VolumeController")
        val lightField = fields.single { it.typeName == light.declaringClass.name }
        val controls = fields.single { it.className == player.name && it.typeName == lightField.className }
            .getFieldInstance(dex.loader).apply { isAccessible = true }
        val brightness = lightField.getFieldInstance(dex.loader).apply { isAccessible = true }
        val volume = calls.single {
            it.className == controls.type.name && it.paramCount == 0 && it.returnTypeName == sound.declaringClass.name
        }.getMethodInstance(dex.loader).apply { isAccessible = true }
        val stop = dex.method("live player level stop") {
            matcher { declaredClass(player); name("onScrollStop"); paramTypes("int", "float", "boolean"); returnType("void") }
        }.getMethodInstance(dex.loader)
        return LevelControllers(controls, start.getMethodInstance(dex.loader), stop) { view, kind, delta ->
            val controller = if (kind == 5) brightness.get(view) else volume.invoke(view)
            if (controller != null) (if (kind == 5) light else sound).invoke(controller, delta)
        }
    }
}
