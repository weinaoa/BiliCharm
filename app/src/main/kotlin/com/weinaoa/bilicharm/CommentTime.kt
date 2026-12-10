/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Returns null when the host's relative description should be retained verbatim. */
internal object CommentTime {
    private val day = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.CHINA)
    private val year = DateTimeFormatter.ofPattern("MM月dd日 HH:mm:ss", Locale.CHINA)
    private val full = DateTimeFormatter.ofPattern("uuuu年MM月dd日 HH:mm:ss", Locale.CHINA)

    fun format(epochSeconds: Long, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        // Zero, future values, and millisecond timestamps are not valid past comment seconds.
        if (epochSeconds <= 0 || epochSeconds > now.epochSecond || now.epochSecond - epochSeconds < 3600) return null
        val comment = Instant.ofEpochSecond(epochSeconds).atZone(zone)
        val current = now.atZone(zone)
        return when {
            comment.toLocalDate() == current.toLocalDate() -> day
            comment.year == current.year -> year
            else -> full
        }.format(comment)
    }
}
