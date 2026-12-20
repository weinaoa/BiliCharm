/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference

/** Observe the engine after a native playback-speed request. */
internal object PlayerSpeedDiagnostics {
    fun install(loader: ClassLoader) {
        val main = Handler(Looper.getMainLooper())
        val floatType = Float::class.javaPrimitiveType
        for ((name, legacy) in listOf(
            "com.bilibili.ijk.IJKPlayerImpl" to false,
            "tv.danmaku.ijk.media.player.IjkMediaPlayer" to true
        )) {
            val type = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            val get = runCatching { if (legacy) type.getMethod("getSpeed", floatType) else type.getMethod("getSpeed") }
                .getOrNull() ?: continue
            val set = type.declaredMethods.singleOrNull {
                it.name == "setSpeed" && it.parameterCount == (if (legacy) 1 else 2) && it.parameterTypes[0] == floatType
            } ?: continue
            HookRuntime.hookMethod(set, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable()) return
                    val player = WeakReference(param.thisObject ?: return)
                    val requested = param.args[0]
                    val engine = if (legacy) "legacy" else "IJK"
                    DiagnosticLogs.record("PLAYER_SPEED_REQUEST", "engine=" + engine + " speed=" + requested)
                    main.postDelayed({
                        val instance = player.get() ?: return@postDelayed
                        runCatching { if (legacy) get.invoke(instance, 1f) else get.invoke(instance) }
                            .onSuccess { actual ->
                                // Bilibili can map the nominal 2x setting to 1.99 before calling IJK.
                                val nominal = if (requested == 1.99f && actual == 1.99f) " hostMenu=2.0" else ""
                                HookRuntime.log("PLAYER_SPEED_ENGINE legacy=$legacy requested=$requested actual=$actual$nominal")
                            }
                    }, 250)
                }
            })
        }
    }
}
