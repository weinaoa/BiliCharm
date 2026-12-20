/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import io.github.libxposed.api.XposedInterface
import java.util.function.Consumer

/** Select the tablet destination before the host starts laying out the player and chat. */
internal object LiveDirectFullscreenHook {
    fun install(dex: HostDex, settings: () -> Config) {
        val mode = dex.loader.loadClass("com.bilibili.bililive.blps.playerwrapper.adapter.PlayerScreenMode")
        val full = mode.enumConstants.single { (it as Enum<*>).name == "LANDSCAPE" }
        val orientation = dex.method("live player orientation update") {
            matcher {
                paramTypes(mode.name)
                returnType("void")
                usingStrings("RoomOrientationModel", "bundle_key_player_params_live_room_hb_screen_status")
            }
        }
        val init = dex.method("live tablet interaction init") {
            searchPackages("com.bilibili.bililive.room")
            matcher { paramTypes("boolean"); returnType("void"); usingStrings("initInteraction setScreenMode=") }
        }
        val setter = init.invokes.distinctBy { it.descriptor }.single {
            it.paramTypeNames == listOf(mode.name) && it.returnTypeName == "void"
        }
        val player = dex.loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.LiveRoomPlayerViewModel")
        val current = player.getMethod("getScreenMode")
        val set = setter.getMethodInstance(dex.loader)
        check(set.declaringClass.isAssignableFrom(player) && current.returnType == mode)
        check(init.usingFields.any { it.field.className == mode.name && it.field.name == "HD_HALF_LAND" })
        val initializing = ThreadLocal<Boolean>()
        val hooks = mutableListOf<MethodHook.Unhook>()
        try {
            // The same setter also handles manual taps on the arrow. Leave those alone.
            hooks += HookRuntime.hookMethod(init.getMethodInstance(dex.loader), object : MethodHook() {
                override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                    if (initializing.get() == true) return chain.proceed()
                    initializing.set(true)
                    return try { chain.proceed() } finally { initializing.remove() }
                }
            })
            hooks += HookRuntime.hookMethod(set, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val requested = (p.args[0] as? Enum<*>)?.name
                    if (requested != "HD_HALF_LAND" || !player.isInstance(p.thisObject)) return
                    val entering = initializing.get() == true ||
                        (current.invoke(p.thisObject) as? Enum<*>)?.name == "VERTICAL_FULLSCREEN"
                    if (LiveGesturePolicy.directFullscreen(settings(), requested, entering)) {
                        p.args[0] = full
                        FeatureProbe.DIRECT.applied()
                    }
                }
            })
            hooks += HookRuntime.hookMethod(orientation.getMethodInstance(dex.loader), object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    if (LiveGesturePolicy.directFullscreen(settings(), (p.args[0] as? Enum<*>)?.name, true)) {
                        p.args[0] = full
                        FeatureProbe.DIRECT.applied()
                    }
                }
            })
        } catch (failure: Throwable) {
            hooks.asReversed().forEach { it.unhook() }
            throw failure
        }
        HookRuntime.log("LIVE_DIRECT_FULLSCREEN_READY")
    }
}
