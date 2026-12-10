/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.security.MessageDigest

internal object SettingsSaveContract {
    const val ACTION = "com.weinaoa.bilicharm.SAVE_SETTINGS"
    fun allowed(caller: String?, action: String?) = caller == "tv.danmaku.bili" && action == ACTION
    fun nextRevision(previous: Long, now: Long): Long = maxOf(previous + 1, now)
    fun useRemote(local: Long, remote: Long, pending: Boolean) = !pending && remote > 0 && remote >= local
    fun cacheWriter(process: String?) = process == "tv.danmaku.bili"
    fun digest(json: String): String = MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
}
