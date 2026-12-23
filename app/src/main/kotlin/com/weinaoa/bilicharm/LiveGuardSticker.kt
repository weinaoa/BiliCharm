// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import org.json.JSONException
import org.json.JSONObject

/** Filter only the live player's copy of the timed sticker metadata. */
internal object LiveGuardSticker {
    private const val COMMAND = "DYNAMIC_STICKERS"

    fun filter(payload: String): String? {
        try {
            val root = JSONObject(payload)
            val stickers = root.optJSONObject(COMMAND)?.optJSONArray("dynamic_stickers") ?: return null
            val size = stickers.length()
            for (index in size - 1 downTo 0) {
                val item = stickers.optJSONObject(index)?.optJSONObject("item") ?: continue
                // The Chronos /sticker route uses 1 for the fleet panel and 3 for a gift.
                if (item.opt("dynamicStickerEnum") == 1) stickers.remove(index)
            }
            return if (stickers.length() == size) null else root.toString()
        } catch (_: JSONException) {
            return null
        }
    }

    fun install(dex: HostDex, settings: () -> Config) {
        val handler = "com.bilibili.bililive.room.ui.danmaku.chronos.handler"
        val dispatch = dex.method("live Chronos SEI dispatch") {
            searchPackages(handler)
            matcher {
                name("invokeSuspend")
                usingStrings("sei_data")
                addInvoke { name("setSeiCmd"); paramTypes("java.lang.String"); returnType("void") }
            }
        }
        val sender = dex.method("live Chronos SEI sender") {
            searchPackages(handler)
            matcher {
                paramCount(4)
                returnType("void")
                addInvoke { declaredClass(dispatch.className); name("<init>") }
            }
        }.getMethodInstance(dex.loader)
        val types = sender.parameterTypes
        val command = types.indices.single { types[it] == String::class.java }
        val data = types.indices.single { types[it] == ByteArray::class.java }
        require(types.count { it == Long::class.javaPrimitiveType } == 2)
        HookRuntime.hookMethod(sender, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (param.args[command] != COMMAND || !LiveComponent.GUARD_STICKER.hidden(settings())) return
                val bytes = param.args[data] as? ByteArray ?: return
                val filtered = filter(bytes.toString(Charsets.UTF_8)) ?: return
                param.args[data] = filtered.toByteArray(Charsets.UTF_8)
                LiveComponent.GUARD_STICKER.applied()
            }
        })
    }
}
