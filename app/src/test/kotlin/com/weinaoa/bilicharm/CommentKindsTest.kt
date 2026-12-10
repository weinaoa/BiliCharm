/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object CommentKindsTest {
    @JvmStatic fun main(args: Array<String>) {
        val at = CommentRecord("@甲 @乙 ", 0, mentions = mapOf("甲" to 1L, "乙" to 2L))
        fun filter(key: String) = CommentFilter(Config().with(CommentFilter.ENABLED, true).with(key, true))
        check(filter(CommentFilterOptions.ONLY_AT).blocks(at))
        check(!filter(CommentFilterOptions.ONLY_AT).blocks(at.copy(message = "来看看 @甲 @乙")))
        check(filter(CommentFilterOptions.ANY_AT).blocks(at.copy(message = "来看看 @甲 @乙")))
        check(!filter(CommentFilterOptions.ANY_AT).blocks(at.copy(mentions = emptyMap())))
        check(!filter(CommentFilterOptions.ONLY_AT).blocks(at.copy(pictures = true)))
        check(!filter(CommentFilterOptions.ONLY_AT).blocks(at.copy(note = true)))
        val reply = at.copy(message = "回复 @甲 : @乙 ", replyTo = "甲")
        check(CommentKinds.mentions(reply) == mapOf("乙" to 2L))
        check(filter(CommentFilterOptions.ONLY_AT).blocks(reply))
        check(!filter(CommentFilterOptions.ANY_AT).blocks(reply.copy(mentions = mapOf("甲" to 1L))))
        check(filter(CommentFilterOptions.ANY_AT).blocks(reply.copy(message = "回复 @甲 : 再次 @甲 ", mentions = mapOf("甲" to 1L))))
        check(!filter(CommentFilterOptions.ONLY_AT).blocks(at.copy(message = "@甲乙", mentions = mapOf("甲" to 1L))))
        check(!filter(CommentFilterOptions.ANY_AT).blocks(CommentRecord("a@example.com @普通文字", 0)))
        val ai = CommentKinds.aiUids.first()
        check(CommentKinds.aiUids.size == 28)
        check(filter(CommentFilterOptions.CALL_AI).blocks(at.copy(mentions = mapOf("假名" to ai))))
        check(!filter(CommentFilterOptions.CALL_AI).blocks(at.copy(mentions = mapOf("AI助手" to 1L))))
        check(filter(CommentFilterOptions.AI).blocks(at.copy(uid = ai)))
        check(!filter(CommentFilterOptions.AI).blocks(at.copy(uid = null)))
        for (body in listOf("https://b23.tv/mall-abc", "领券", "HTTPS://BILI2233.CN/cm-abc", "https://gaoneng.bilibili.com/a")) {
            check(filter(CommentFilterOptions.ADS).blocks(CommentRecord(body, 0)))
        }
        check(!filter(CommentFilterOptions.ADS).blocks(CommentRecord("https://b23.tv/normal", 0)))
        val ad = CommentRecord("带货", 0, links = setOf("https://b23.tv/mall-1"))
        check(filter(CommentFilterOptions.ADS).blocks(ad))
        check(!CommentFilter(Config().with(CommentFilter.ENABLED, true).with(CommentFilterOptions.ADS, true).with(CommentFilterOptions.LINK, true)).blocks(ad))
        check(!CommentKinds.hasLink(ad.copy(links = setOf("https://search.bilibili.com/all?keyword=a"))))
        val emoji = filter(CommentFilterOptions.EMOJI)
        for (body in listOf("😀 😀", "👨‍👩‍👧‍👦", "1️⃣", "🇨🇳", "❤️")) check(emoji.blocks(CommentRecord(body, 0))) { body }
        check(emoji.blocks(CommentRecord("[笑哭] [笑哭]", 0, emotes = setOf("[笑哭]"))))
        for (body in listOf("", " ", "123", "[普通文本]", "hello😀", ":)", "字")) check(!emoji.blocks(CommentRecord(body, 0))) { body }
        check(!emoji.blocks(CommentRecord("😀", 0, pictures = true)))
        check(!emoji.blocks(CommentRecord("😀", 0, note = true)))
        val avatar = filter(CommentFilterOptions.NO_FACE)
        check(avatar.blocks(at.copy(defaultAvatarNonVip = true)))
        check(!avatar.blocks(at.copy(defaultAvatarNonVip = false)))
        check(!avatar.blocks(at))
        println("Comment types: real mentions/reply prefix, AI UID identity, promotions, emoji/text/image distinctions and fail-open avatar metadata passed")
    }
}
