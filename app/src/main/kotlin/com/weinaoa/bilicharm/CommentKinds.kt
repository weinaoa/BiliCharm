/* SPDX-License-Identifier: GPL-3.0-or-later
 * AI account list, promotion pattern and classification approach adapted from
 * festoney8/bilibili-cleaner, Copyright (c) 2023 festoney8, MIT.
 * Pinned source: 851470b7fab732e4a456bce9030dd350a5385341.
 */
package com.weinaoa.bilicharm

import java.util.regex.Pattern

internal object CommentKinds {
    val aiUids = setOf(8455326L, 234978716L, 1141159409L, 437175450L, 1692825065L, 690155730L,
        689670224L, 3494380876859618L, 1168527940L, 439438614L, 1358327273L, 3546376048741135L,
        9868463L, 358243654L, 393788832L, 91394217L, 473018527L, 3546639035795567L, 605801219L,
        3546740500204293L, 1835753760L, 3546765074630961L, 13339272L, 3546880084544175L,
        3546850168670261L, 3461574540921489L, 402404792L, 1095342058L)
    private val ad = Pattern.compile("(bili2233\\.cn|b23\\.tv)/(mall-|cm-)|领券|gaoneng\\.bilibili\\.com", Pattern.CASE_INSENSITIVE)
    private val url = Regex("https?://[^\\s<>]+", RegexOption.IGNORE_CASE)
    private val keycaps = Regex("[0-9#*]\\uFE0F?\\u20E3")
    private val noise = Regex("[\\s\\u200B\\u200C\\u200D\\uFEFF]+")

    private fun mention(name: String) = Regex("@${Regex.escape(name)}(?=\\s|$|[\\u200B\\uFEFF，,。.!！?？:：;；])")
    private fun withoutReplyPrefix(c: CommentRecord): String {
        var text = c.message
        if (!c.replyTo.isNullOrBlank()) {
            text = text.replace(Regex("^\\s*回复\\s*@${Regex.escape(c.replyTo)}\\s*[:：]"), "")
        }
        return text
    }
    fun mentions(c: CommentRecord) = c.mentions.filterKeys { it != c.replyTo || mention(it).containsMatchIn(withoutReplyPrefix(c)) }

    fun pureText(c: CommentRecord): String {
        var text = withoutReplyPrefix(c)
        for (name in mentions(c).keys.sortedByDescending(String::length)) text = text.replace(mention(name), " ")
        return text.replace(noise, " ").trim()
    }

    fun onlyMentions(c: CommentRecord) = mentions(c).isNotEmpty() && !c.pictures && !c.note && pureText(c).isEmpty()
    fun hasLink(c: CommentRecord) = (c.links + url.findAll(c.message).map { it.value }.toSet())
        .any { it.startsWith("http", true) && !it.contains("search.bilibili.com", true) }
    fun advertising(c: CommentRecord) = ad.matcher(c.message + " " + c.links.joinToString(" ")).find()

    fun emojiOnly(c: CommentRecord): Boolean {
        if (c.pictures || c.note) return false
        var text = pureText(c)
        if (text.isBlank()) return false
        var found = false
        for (key in c.emotes.sortedByDescending(String::length)) {
            val token = if (key.startsWith('[')) key else "[$key]"
            if (text.contains(token)) { found = true; text = text.replace(token, " ") }
        }
        text = keycaps.replace(text) { found = true; " " }
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i); i += Character.charCount(cp)
            when {
                cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in setOf(0x00A9, 0x00AE, 0x203C, 0x2049, 0x2122, 0x2139) -> found = true
                Character.isWhitespace(cp) || cp in setOf(0x200B, 0x200C, 0x200D, 0xFE0E, 0xFE0F, 0xFEFF) -> Unit
                else -> return false
            }
        }
        return found
    }
}
