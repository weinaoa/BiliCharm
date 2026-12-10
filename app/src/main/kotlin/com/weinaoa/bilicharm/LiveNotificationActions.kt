// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.PendingIntent
import android.app.Service
import android.content.Intent

internal class LiveNotificationActions(helper: Class<*>, service: Class<*>, dex: HostDex) {
    private val prefix = "com.bilibili.player.music.notification."
    private val named = if (dex.known895) {
        val roles = listOf("pause", "play", "stop", "toggle_mode", "rewind")
        val init = dex.method("live notification actions") {
            matcher { declaredClass(helper); name("<init>"); usingStrings(roles.map { prefix + it }) }
        }
        require(init.usingStrings.filter { it.startsWith(prefix) } == roles.map { prefix + it })
        val fields = init.usingFields.filter {
            it.usingType.isWrite() && it.field.className == helper.name && it.field.typeName == PendingIntent::class.java.name
        }.map { it.field.getFieldInstance(dex.loader).apply { isAccessible = true } }
        require(fields.size == roles.size && fields.distinct().size == roles.size)
        roles.zip(fields).toMap()
    } else emptyMap()

    init {
        if (!dex.known895) {
            // New hosts register these package-scoped broadcasts without storing three tokens.
            dex.method("registered live controls") {
                matcher {
                    declaredClass(service)
                    name("onCreate")
                    usingStrings(prefix + "pause", prefix + "play", prefix + "stop")
                }
            }
        }
    }

    fun get(service: Service, instance: Any?, role: String): PendingIntent? {
        named[role]?.let { return it.get(instance) as? PendingIntent }
        return PendingIntent.getBroadcast(service, 0, Intent(prefix + role).setPackage(service.packageName),
            PendingIntent.FLAG_IMMUTABLE)
    }
}
