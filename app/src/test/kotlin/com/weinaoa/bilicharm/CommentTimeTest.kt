/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.time.Instant
import java.time.ZoneId

object CommentTimeTest {
    @JvmStatic fun main(args: Array<String>) {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = Instant.parse("2026-11-12T12:50:34Z")
        fun at(iso: String, expected: String?, current: Instant = now, tz: ZoneId = zone) {
            check(CommentTime.format(Instant.parse(iso).epochSecond, current, tz) == expected) { iso }
        }
        at("2026-11-12T12:50:34Z", null)
        at("2026-11-12T12:49:34Z", null)
        at("2026-11-12T11:50:35Z", null)
        at("2026-11-12T11:50:34Z", "19:50:34")
        at("2026-11-12T00:00:00Z", "08:00:00")
        at("2026-11-11T15:59:59Z", "11月11日 23:59:59")
        at("2026-01-01T00:00:01Z", "01月01日 08:00:01")
        at("2025-11-12T11:50:34Z", "2025年11月12日 19:50:34")
        at("2024-02-29T11:50:34Z", "2024年02月29日 19:50:34")
        at("2026-11-12T12:50:35Z", null)
        check(CommentTime.format(0, now, zone) == null)
        check(CommentTime.format(-1, now, zone) == null)
        check(CommentTime.format(now.toEpochMilli(), now, zone) == null)
        val midnight = Instant.parse("2026-12-31T16:10:00Z")
        at("2026-12-31T15:40:00Z", null, midnight)
        at("2026-12-31T15:10:00Z", "2026年12月31日 23:10:00", midnight)
        at("2026-11-11T16:30:00Z", "11月11日 16:30:00", now, ZoneId.of("UTC"))
        // DST folds still compare elapsed seconds; both occurrences retain their local hour.
        at("2026-11-01T05:30:00Z", "01:30:00", Instant.parse("2026-11-01T06:30:00Z"), ZoneId.of("America/New_York"))
        check(!Config().b("COMMENT_PRECISE_TIME"))
        check(Config().with("COMMENT_PRECISE_TIME", true).b("COMMENT_PRECISE_TIME"))
        check(SettingsSearch.find("评论时间").any { it.field.key == "COMMENT_PRECISE_TIME" })
        println("Comment time: 20 checks passed")
    }
}
