// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.os.Handler
import android.os.Looper
import java.lang.reflect.Modifier

/** Observe public SC delivery, not the animation queue or pending moderation items. */
internal object LiveSuperChatHook : HookActivityLifecycle() {
    const val ADD = "onNewSuperChatItem, id = "
    const val INIT = "initSuperChatItems, size = "
    const val DELETE = "removeSuperChatItems"
    private val main = Handler(Looper.getMainLooper())
    private val history = SuperChatHistory()
    private val entries = mutableMapOf<Activity, SuperChatEntry>()
    private lateinit var settings: () -> Config
    private lateinit var playerRoom: (android.view.View) -> Long

    fun install(dex: HostDex, config: () -> Config) {
        val item = dex.loader.loadClass("com.bilibili.bililive.biz.uicommon.beans.SuperChatItem")
        val reader = SuperChatReader(item)
        fun find(tag: String, parameter: Class<*>) = dex.method("live SC $tag") {
            searchPackages("com.bilibili.bililive")
            matcher {
                paramTypes(parameter.name)
                returnType("void")
                usingStrings(tag)
            }
        }.getMethodInstance(dex.loader).also { require(!Modifier.isStatic(it.modifiers)) }
        val add = find(ADD, item)
        val init = find(INIT, List::class.java)
        val delete = find(DELETE, List::class.java)
        val model = add.declaringClass
        require(init.declaringClass == model && delete.declaringClass == model && init != delete)
        val room = model.getMethod("getRoomId")
        val player = dex.loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.container.LiveRoomPlayerContainerView")
        val vm = player.declaredFields.single {
            !Modifier.isStatic(it.modifiers) && it.type.name.endsWith(".LiveRoomPlayerViewModel")
        }.apply { isAccessible = true }
        val current = vm.type.getMethod("getRoomId")
        require(room.returnType == Long::class.javaPrimitiveType && current.returnType == room.returnType)
        playerRoom = { view ->
            if (!player.isInstance(view)) 0L else vm.get(view)?.let { current.invoke(it) as Long } ?: 0L
        }
        settings = config
        val callback = object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable() || !FeatureProbe.LIVE_SC.enabled(config())) return
                val target = param.thisObject ?: return
                val arg = param.args.singleOrNull() ?: return
                val batch = when (param.method) {
                    init -> (arg as List<*>).mapNotNull(reader::read)
                    add -> listOfNotNull(reader.read(arg))
                    else -> emptyList()
                }
                val removed = if (param.method == delete) (arg as List<*>).filterIsInstance<Long>() else emptyList()
                if (batch.isEmpty() && removed.isEmpty()) return
                // The first room response can call init just before setRoomId on the same stack.
                val bound = room.invoke(target) as Long
                main.post {
                    if (!FeatureProbe.LIVE_SC.enabled(config())) return@post
                    runCatching {
                        val number = if (bound > 0) bound else room.invoke(target) as Long
                        if (number <= 0) return@runCatching
                        val changed = if (removed.isEmpty()) history.receive(number, batch) else history.remove(number, removed)
                        if (changed) {
                            FeatureProbe.LIVE_SC.applied()
                            entries.values.forEach { it.changed(number) }
                        }
                    }.onFailure { FeatureAdapter.LIVE_SC.failure("更新失败", it) }
                }
            }
        }
        val registrations = mutableListOf<MethodHook.Unhook>()
        try {
            for (method in listOf(delete, init, add)) registrations += HookRuntime.hookMethod(method, callback)
        } catch (error: Throwable) {
            registrations.forEach { it.unhook() }
            throw error
        }
        HookRuntime.log("LIVE_SC_READY")
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3") return
        val config = settings()
        if (!FeatureProbe.LIVE_SC.enabled(config)) return
        runCatching {
            entries.getOrPut(activity) { SuperChatEntry(activity, history, playerRoom, config.s("APP_LANGUAGE")) }
        }.onFailure {
            FeatureAdapter.LIVE_SC.failure("入口不可用", it)
            HookRuntime.log("LIVE_SC_ENTRY_UNSUPPORTED: ${it.javaClass.simpleName}")
        }
    }

    override fun onActivityPaused(activity: Activity) { entries[activity]?.dismissPanel() }
    override fun onActivityStopped(activity: Activity) { entries.remove(activity)?.close() }
    override fun onActivityDestroyed(activity: Activity) = onActivityStopped(activity)

    fun clear() {
        main.post {
            entries.values.forEach { it.close() }
            entries.clear()
            history.reset()
        }
    }
}

/** Copy only presentation fields. Never retain host objects, account IDs or tokens. */
internal class SuperChatReader(private val item: Class<*>) {
    private fun Class<*>.field(name: String, expected: Class<*>? = null) = getDeclaredField(name).apply {
        require(!Modifier.isStatic(modifiers) && (expected == null || type == expected))
        isAccessible = true
    }
    private val id = item.field("id", java.lang.Long.TYPE)
    private val price = item.field("price", java.lang.Integer.TYPE)
    private val message = item.field("message", String::class.java)
    private val start = item.field("startTime", java.lang.Long.TYPE)
    private val end = item.field("endTime", java.lang.Long.TYPE)
    private val user = item.field("userInfo")
    private val name = user.type.field("userName", String::class.java)
    private val face = runCatching { item.getMethod("getFace").takeIf { it.returnType == String::class.java } }.getOrNull()
    private val guard = runCatching { item.getMethod("getAnchorGuardLevel").takeIf { it.returnType == Integer.TYPE } }.getOrNull()
    private val translated = runCatching { item.field("messageTrans", String::class.java) }.getOrNull()
    private val mystery = item.getMethod("isMystery").also { require(it.returnType == java.lang.Boolean.TYPE) }
    private val info = runCatching { item.field("uinfo") }.getOrNull()
    // Use the host's display getters, which filter medal types. Older clients may
    // lack these methods. Never retain the account or the host's medal object.
    private val medal = runCatching {
        val primary = item.getMethod("getMedalInfo").also { require(!Modifier.isStatic(it.modifiers)) }
        val type = primary.returnType
        val group = runCatching { item.getMethod("getGroupMedal") }.getOrNull()
            ?.takeIf { !Modifier.isStatic(it.modifiers) && it.returnType == type }
        val label = type.field("medalName", String::class.java)
        val level = type.field("medalLevel", Integer.TYPE)
        fun color(method: String) = type.getMethod(method).also {
            require(!Modifier.isStatic(it.modifiers) && it.returnType == Integer.TYPE)
        }
        val startColor = color("getMedalColorStart")
        val endColor = color("getMedalColorEnd")
        val textColor = color("getMedalColorText")
        fun readMedal(value: Any): SuperChatMedal? {
            val badge = primary.invoke(value) ?: group?.invoke(value) ?: return null
            val text = (label.get(badge) as? String)?.takeIf { it.isNotBlank() } ?: return null
            val number = level.getInt(badge).takeIf { it > 0 } ?: return null
            fun tint(method: java.lang.reflect.Method, fallback: Int) =
                (method.invoke(badge) as Int).takeIf { it ushr 24 != 0 } ?: fallback
            val start = tint(startColor, 0xff546b86.toInt())
            return SuperChatMedal(text, number, start, tint(endColor, start), tint(textColor, -1))
        }
        ::readMedal
    }.getOrNull()
    private val displayName = info?.let {
        runCatching {
            item.classLoader!!.loadClass("com.bilibili.bililive.uinfo.LiveUserInfoKt")
                .getMethod("getLiveUserInfoName", it.type, String::class.java)
                .takeIf { method -> Modifier.isStatic(method.modifiers) && method.returnType == String::class.java }
        }.getOrNull()
    }

    fun read(value: Any?): SuperChat? {
        if (value == null || !item.isInstance(value)) return null
        val text = (message.get(value) as? String)?.takeIf { it.isNotBlank() } ?: return null
        val anonymous = mystery.invoke(value) == true
        val sender = if (anonymous) "" else {
            val fallback = user.get(value)?.let { name.get(it) as? String }.orEmpty()
            runCatching { displayName?.invoke(null, info?.get(value), fallback) as? String }.getOrNull() ?: fallback
        }
        val sent = start.getLong(value).takeIf { it in 1..MAX_SECONDS } ?: System.currentTimeMillis() / 1000
        val expires = end.getLong(value).takeIf { it in sent..MAX_SECONDS } ?: 0L
        val avatar = if (anonymous) null else runCatching {
            val raw = (face?.invoke(value) as? String) ?: return@runCatching null
            val url = when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("http://") -> "https://" + raw.removePrefix("http://")
                else -> raw
            }
            val uri = java.net.URI(url)
            url.takeIf { uri.scheme == "https" && uri.host?.endsWith(".hdslb.com") == true && uri.userInfo == null }
        }.getOrNull()
        val level = if (anonymous) 0 else runCatching { guard?.invoke(value) as? Int }.getOrNull() ?: 0
        val translation = (translated?.get(value) as? String)?.takeIf { it.isNotBlank() && it != text }
        val badge = if (anonymous) null else runCatching { medal?.invoke(value) }.getOrNull()
        return SuperChat(id.getLong(value), sender, text, price.getInt(value), sent, expires, avatar, level, translation, badge)
    }

    private companion object { const val MAX_SECONDS = 253402300799L }
}
