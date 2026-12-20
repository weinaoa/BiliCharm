// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Notification
import android.graphics.Bitmap
import android.media.session.MediaSession
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object MediaNotificationLocator {
    private const val PACKAGE = "tv.danmaku.bili.ui.player.notification"

    data class Target(val build: Method, val session: Field, val getSession: Method)

    fun resolve(dex: HostDex): Target {
        val loader = dex.loader
        val candidates = mutableSetOf<Target>()
        dex.each { bridge ->
            val matches = bridge.findMethod("media controls") {
                searchPackages(PACKAGE)
                matcher {
                    paramTypes(Bitmap::class.java)
                    returnType(Notification::class.java)
                    // The dispatcher selects the media-controls style. Its individual
                    // style builders have the same signature and session holder.
                    usingStrings("build notification media controls")
                }
            }
            for (match in matches) {
                val method = match.getMethodInstance(loader)
                for (owner in generateSequence(method.declaringClass) { it.superclass }) {
                    for (field in owner.declaredFields) {
                        target(method, field)?.let(candidates::add)
                    }
                }
            }
        }
        val selected = candidates.singleOrNull() ?: throw NoSuchMethodException(
            "Expected one notification builder/session pair, found ${candidates.size}"
        )
        android.util.Log.i("BiliCharm", "MEDIA_NOTIFICATION_DEX_MATCH ${selected.build}")
        return selected
    }

    private fun target(method: Method, field: Field): Target? {
        if (method.returnType != Notification::class.java || Modifier.isStatic(method.modifiers) ||
            Modifier.isAbstract(method.modifiers) || Modifier.isStatic(field.modifiers)) return null
        val getter = try {
            field.type.getMethod("getMediaSession")
        } catch (_: NoSuchMethodException) {
            return null
        }
        // MediaSessionCompat declares getMediaSession() as Object on some versions.
        if (getter.returnType !in listOf(Any::class.java, MediaSession::class.java) ||
            Modifier.isStatic(getter.modifiers)) return null
        field.isAccessible = true
        return Target(method, field, getter)
    }
}
