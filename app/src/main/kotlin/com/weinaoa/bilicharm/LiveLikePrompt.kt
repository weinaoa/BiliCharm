// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import org.json.JSONException
import org.json.JSONObject
import java.lang.reflect.Modifier

/** Only filter the live guide's card feed. Player overlays use the same Chronos engine. */
internal object LiveLikePrompt {
    // DM_INTERACTION also carries follow, gift and share cards. Only 106 is LiveRoomComboLikeInfo.
    private const val LIKE_TYPE = 106

    fun isLikeCommand(payload: String): Boolean {
        if (!payload.contains("DM_INTERACTION")) return false
        return try {
            val json = JSONObject(payload)
            json.opt("cmd") == "DM_INTERACTION" && json.optJSONObject("data")?.opt("type") == LIKE_TYPE
        } catch (_: JSONException) {
            false
        }
    }

    // Re-entering during a combo delivers it in the initial room snapshot, before any CMD.
    fun withoutInitialLike(payload: String): String? {
        if (!payload.contains("dm_combo")) return null
        return try {
            val json = JSONObject(payload)
            val data = json.optJSONObject("data") ?: return null
            if (data.optJSONObject("dm_combo")?.opt("type") != LIKE_TYPE) return null
            data.remove("dm_combo")
            json.toString()
        } catch (_: JSONException) {
            null
        }
    }

    fun install(dex: HostDex, settings: () -> Config) {
        val widget = "com.bilibili.common.chronoscommon.widgetView"
        val info = dex.loader.loadClass("$widget.ChronosWidgetInfo")
        val source = info.getMethod("getSource")
        val payload = info.getMethod("getPayload")
        val timestamp = info.getMethod("getTimestamp")
        val constructor = info.getConstructor(String::class.java, Long::class.javaObjectType, String::class.java)
        require(source.returnType == String::class.java && payload.returnType == String::class.java)
        val observer = dex.method("live guide card data") {
            searchPackages("com.bilibili.bililive.room.ui.chronosguidecard")
            matcher {
                returnType("void")
                usingStrings("chronosCardView updateData token:")
                addInvoke { declaredClass(info); name("getSource"); paramTypes(); returnType("java.lang.String") }
                addInvoke {
                    declaredClass("$widget.ChronosWidgetView")
                    name("updateData")
                    paramTypes("java.util.List")
                    returnType("void")
                }
            }
        }.getMethodInstance(dex.loader)
        // Older hosts use a static (container, list) callback. Newer ones erase Observer<List> to Object.
        val parameters = observer.parameterTypes
        val listIndex = when {
            !Modifier.isStatic(observer.modifiers) && parameters.singleOrNull() == Any::class.java -> 0
            Modifier.isStatic(observer.modifiers) && parameters.size == 2 &&
                parameters[0] == observer.declaringClass && parameters[1] == List::class.java -> 1
            else -> throw NoSuchMethodException("Unexpected live guide callback signature")
        }
        HookRuntime.hookMethod(observer, object : MethodHook() {
            private var reported = false

            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!LiveComponent.LIKE.hidden(settings())) return
                val cards = param.args[listIndex] as? List<*> ?: return
                var remaining: MutableList<Any?>? = null
                for (index in cards.indices.reversed()) {
                    val card = cards[index]
                    if (!info.isInstance(card)) continue
                    val from = source.invoke(card)
                    if (from != "CMD" && from != "ROOM_INFO") continue
                    val raw = payload.invoke(card) as? String ?: continue
                    val replacement = if (from == "ROOM_INFO") {
                        val filtered = withoutInitialLike(raw) ?: continue
                        constructor.newInstance(from, timestamp.invoke(card), filtered)
                    } else {
                        if (!isLikeCommand(raw)) continue
                        null
                    }
                    // Copy on the first match. The host can share the original list with other observers.
                    val output = remaining ?: cards.toMutableList<Any?>().also { remaining = it }
                    if (replacement == null) output.removeAt(index) else output[index] = replacement
                }
                val output = remaining ?: return
                if (output.isEmpty()) param.setResult(null) else param.args[listIndex] = output
                LiveComponent.LIKE.applied()
                if (!reported) {
                    reported = true
                    DiagnosticLogs.record("LIVE_HIDE_LIKE", "Filtered live like prompt")
                }
            }
        })
    }
}
