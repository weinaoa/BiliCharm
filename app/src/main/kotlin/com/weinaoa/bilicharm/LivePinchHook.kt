// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.MotionEvent
import android.view.View
import java.lang.reflect.Method

/** Select the live player's persistent zoom path, including its own reset action. */
internal object LivePinchHook {
    private const val PLAYER = "com.bilibili.bililive.room.ui.roomv3.player.container.LiveRoomPlayerContainerView"
    private const val LAYOUT = "com.bilibili.bililive.blps.widget.gesture.ResizableLayout"

    fun install(dex: HostDex, config: () -> Config) {
        val init = dex.method("live pinch scale limits") {
            matcher {
                declaredClass(PLAYER)
                paramCount(0)
                returnType("void")
                usingStrings("onPlayerSdkInitialized")
            }
        }
        fun limit(name: String) = init.invokes.distinctBy { it.descriptor }.single {
            it.className == LAYOUT && it.name == name && it.paramTypeNames == listOf("float") &&
                it.returnTypeName == "void"
        }.getMethodInstance(dex.loader)
        val minScale = limit("setMinScaleFactor")
        val maxScale = limit("setMaxScaleFactor")
        // Limiting the range alone would still reset on ACTION_UP and suppress the reset button.
        val touch = dex.method("live pinch release") {
            matcher {
                declaredClass(LAYOUT)
                name("onTouchEvent")
                paramTypes("android.view.MotionEvent")
                returnType("boolean")
                addInvoke { declaredClass(LAYOUT); name("reset"); paramCount(0) }
            }
        }
        val reset = dex.method("live pinch reset control") {
            matcher {
                declaredClass(PLAYER)
                paramTypes("boolean")
                returnType("void")
                addInvoke { declaredClass(LAYOUT); name("isResized"); paramCount(0) }
            }
        }
        val flag = init.invokes.distinctBy { it.descriptor }.single { candidate ->
            candidate.className.startsWith("com.bilibili.bililive.infra.util.ff.") &&
                candidate.paramCount == 0 && candidate.returnTypeName == "boolean" &&
                touch.invokes.any { it.descriptor == candidate.descriptor } &&
                reset.invokes.any { it.descriptor == candidate.descriptor }
        }
        HookRuntime.hookMethod(flag.getMethodInstance(dex.loader), object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (!FeatureProbe.LIVE_PINCH.enabled(config())) return
                p.setResult(false)
                FeatureProbe.LIVE_PINCH.applied()
            }
        })
        // A cold deep link may have initialized the temporary zoom range (1..3) before
        // DexKit finished. Restore the persistent branch's range only at pinch start.
        val player = init.getClassInstance(dex.loader)
        HookRuntime.hookMethod(touch.getMethodInstance(dex.loader), object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val event = param.args[0] as? MotionEvent ?: return
                if (event.actionMasked != MotionEvent.ACTION_POINTER_DOWN || event.pointerCount != 2 ||
                    !player.isInstance(param.thisObject) || !FeatureProbe.LIVE_PINCH.enabled(config())) return
                val view = param.thisObject as View
                if (!view.isShown || view.width <= view.height || view.rootView.width <= view.rootView.height) return
                minScale.invoke(view, 0.2f)
                maxScale.invoke(view, 5f)
            }
        })
        // Hosts without these controller events can still use their original reset observer.
        runCatching { syncReset(dex, reset.getMethodInstance(dex.loader), config) }
            .onFailure {
                FeatureAdapter.LIVE_PINCH.failure("还原屏幕", it)
                HookRuntime.log("LIVE_PINCH_RESET_UNSUPPORTED: $it")
            }
    }

    private fun syncReset(dex: HostDex, reset: Method, config: () -> Config) {
        val events = listOf("Show", "Hide").map { event ->
            dex.method("live pinch controller $event") {
                matcher {
                    declaredClass("com.bilibili.bililive.room.ui.roomv3.player.controller.LiveController")
                    paramCount(0)
                    returnType("void")
                    usingStrings("LivePlayerEventOnMediaController$event")
                }
            }.getMethodInstance(dex.loader)
        }
        check(events.distinct().size == 2)
        val player = reset.declaringClass
        val resized = player.getMethod("isResized")
        check(resized.returnType == Boolean::class.javaPrimitiveType)
        val model = player.declaredFields.single {
            it.type.name == "com.bilibili.bililive.room.ui.roomv3.player.LiveRoomPlayerViewModel"
        }.apply { isAccessible = true }
        val screenMode = model.type.getMethod("getScreenMode")
        reset.isAccessible = true
        val callback = object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable() || !FeatureProbe.LIVE_PINCH.enabled(config())) return
                val controller = param.thisObject as? View ?: return
                if (!controller.isAttachedToWindow) return
                fun id(name: String) = controller.resources.externalIdentifier(name, "id", controller.context.packageName)
                // The controller and the player are siblings in a recycled room page.
                val roomId = id("root_layout")
                val room = generateSequence(controller) { it.parent as? View }.firstOrNull { it.id == roomId } ?: return
                val view = room.findViewById<View>(id("player_biz_container")) ?: return
                if (!player.isInstance(view) || !view.isShown) return
                val mode = (screenMode.invoke(model.get(view) ?: return) as? Enum<*>)?.name
                val button = view.findViewById<View>(id("stub_id_reset_resize"))
                val visible = button?.visibility == View.VISIBLE
                val show = LiveGesturePolicy.pinchReset(mode, controller.isShown, resized.invoke(view) == true)
                if (show != null && show != visible) reset.invoke(view, show)
            }
        }
        events.forEach { HookRuntime.hookMethod(it, callback) }
    }
}
