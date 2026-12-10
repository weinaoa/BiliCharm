/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object CommentFilterTest {
    @JvmStatic fun main(args: Array<String>) {
        val base = Config().with(CommentFilter.ENABLED, true)
        fun config(vararg pairs: Pair<String, Any>) = pairs.fold(base) { c, (key, value) -> c.with(key, value) }
        val c = CommentRecord("促销 ADs", 10, CommentAuthor("大鱼", 3), 42, replyCount = 7)
        val text = config(CommentFilterOptions.TEXT_ON to true, CommentFilterOptions.TEXT to "ads\n/[0-9]+元/\n[.*]")
        check(CommentFilter(text).blocks(c))
        check(CommentFilter(text).blocks(c.copy(message = "ＡＤＳ")))
        check(CommentFilter(text).blocks(c.copy(message = "仅售12元")))
        check(CommentFilter(text).blocks(c.copy(message = "[.*]")))
        check(!CommentFilter(text).blocks(c.copy(message = "正常")))
        check(!CommentFilter(text.with(CommentFilter.ENABLED, false)).blocks(c))
        check(!CommentFilter(base).active)
        val name = config(CommentFilterOptions.NAME_ON to true, CommentFilterOptions.NAMES to "鱼\n/FISH$/")
        check(CommentFilter(name).blocks(c.copy(author = CommentAuthor("大鱼", 6))))
        check(CommentFilter(name).blocks(c.copy(author = CommentAuthor("bigFish", null))))
        check(!CommentFilter(name).blocks(c.copy(message = "鱼", author = CommentAuthor("普通", 1))))
        val level = config(CommentFilterOptions.LEVEL_ON to true, CommentFilterOptions.LEVEL to 4)
        check(CommentFilter(level).blocks(c.copy(author = CommentAuthor("普通", 3))))
        check(!CommentFilter(level).blocks(c.copy(author = CommentAuthor("鱼", 4))))
        check(!CommentFilter(level).blocks(c.copy(author = CommentAuthor(null, null))))
        check(!CommentFilter(level).blocks(c.copy(author = CommentAuthor(null, -1))))
        check(!CommentFilter(level.with(CommentFilterOptions.LEVEL, 0)).active)
        // Independent categories are ORed: neither nickname nor level is a prerequisite for the other.
        val both = name.with(CommentFilterOptions.LEVEL_ON, true).with(CommentFilterOptions.LEVEL, 4)
        check(CommentFilter(both).blocks(c.copy(author = CommentAuthor("普通", 2))))
        check(CommentFilter(both).blocks(c.copy(author = CommentAuthor("鱼", 6))))
        val uid = config(CommentFilterOptions.UID_ON to true, CommentFilterOptions.UIDS to "42\n420")
        check(CommentFilter(uid).blocks(c))
        check(!CommentFilter(uid).blocks(c.copy(uid = 4)))
        check(!CommentFilter(uid).blocks(c.copy(uid = null)))
        val fixtures = listOf(
            CommentFilterOptions.ROOT to c,
            CommentFilterOptions.SUB to c.copy(root = false),
            CommentFilterOptions.UP to c.copy(uploader = true),
            CommentFilterOptions.PIN to c.copy(pinned = true),
            CommentFilterOptions.PICTURES to c.copy(pictures = true),
            CommentFilterOptions.PICTURES to c.copy(note = true),
            CommentFilterOptions.LINK to c.copy(links = setOf("https://example.com")))
        for ((key, record) in fixtures) {
            check(CommentFilter(text).blocks(record))
            check(!CommentFilter(text.with(key, true)).blocks(record)) { key }
        }
        check(!CommentFilter(text.with(CommentFilterOptions.WHITE_UID_ON, true).with(CommentFilterOptions.WHITE_UIDS, "42")).blocks(c))
        check(CommentFilter(text.with(CommentFilterOptions.WHITE_UIDS, "42")).blocks(c))
        val high = text.with(CommentFilterOptions.LIKES, 10)
        check(CommentFilter(high).blocks(c) && !CommentFilter(high).blocks(c.copy(likes = 11)))
        check(CommentFilter(high).blocks(c.copy(likes = -1)))
        val replies = text.with(CommentFilterOptions.REPLIES, 7)
        check(CommentFilter(replies).blocks(c) && !CommentFilter(replies).blocks(c.copy(replyCount = 8)))
        check(CommentFilter(replies).blocks(c.copy(root = false, replyCount = 8)))
        check(CommentFilter(replies).blocks(c.copy(replyCount = null)))
        check(!CommentFilter(config(CommentFilterOptions.ROOT to true)).active)
        check(CommentFilterOptions.canonical(" 鱼 \r\n\n猫\n鱼") == "鱼\n猫")
        for (bad in listOf("/[a-/", "//")) check(runCatching { base.with(CommentFilterOptions.TEXT, bad) }.isFailure)
        for (bad in listOf("1a", "0", "-1", "9223372036854775808")) check(runCatching { base.with(CommentFilterOptions.UIDS, bad) }.isFailure)
        check(runCatching { base.with(CommentFilterOptions.LEVEL, 7) }.isFailure)
        check(runCatching { base.with(CommentFilterOptions.LIKES, -2) }.isFailure)
        check(runCatching { base.with(CommentFilterOptions.TEXT, (1..501).joinToString("\n")) }.isFailure)
        check(runCatching { base.with(CommentFilterOptions.TEXT, "ok\n/[a-/") }.exceptionOrNull()?.message?.contains("第 2 行") == true)
        check(SettingsStore.decode(SettingsStore.encode(both), Config()).config().values == both.values)
        val retired = SettingsStore.decode("""{"COMMENT_FILTER_RULES":"old","COMMENT_FILTER_USER_RULES":"old","COMMENT_PRECISE_TIME":true}""", Config()).config()
        check(retired.b("COMMENT_PRECISE_TIME") && !CommentFilter(retired).active)
        check(Config.FIELDS.none { it.key in setOf("COMMENT_FILTER_RULES", "COMMENT_FILTER_USER_RULES") })
        val draft = SettingsDraft(base); draft.edit(CommentFilterOptions.TEXT, "a\nb"); draft.discard()
        check(draft.current().s(CommentFilterOptions.TEXT).isEmpty())
        check(CommentFilter.disabled(Config(), CommentFilterOptions.UID_ON))
        check(CommentFilter.disabled(base, CommentFilterOptions.UIDS))
        check(!CommentFilter.disabled(uid, CommentFilterOptions.UIDS))
        for (key in CommentFilter.keys) check(SettingsSearch.entries().single { it.field.key == key }.page.startsWith("评论"))
        for (query in listOf("正则匹配", "低等级", "UID", "免过滤", "@")) check(SettingsSearch.find(query).any { it.page.startsWith("评论") })
        println("Comment filters: independent categories, OR, exemption priority, strict boundaries, validation, persistence, retired keys, drafts and routing passed")
    }
}
