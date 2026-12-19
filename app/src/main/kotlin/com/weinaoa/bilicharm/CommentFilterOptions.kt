/* SPDX-License-Identifier: GPL-3.0-or-later
 * Comment filter categories and exemptions reference festoney8/bilibili-cleaner (MIT),
 * commit 851470b7fab732e4a456bce9030dd350a5385341.
 */
package com.weinaoa.bilicharm

import java.text.Normalizer
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

internal object CommentFilterOptions {
    const val UID_ON = "COMMENT_UID_FILTER"
    const val UIDS = "COMMENT_UID_BLACKLIST"
    const val NAME_ON = "COMMENT_NICKNAME_FILTER"
    const val NAMES = "COMMENT_NICKNAME_BLACKLIST"
    const val TEXT_ON = "COMMENT_CONTENT_FILTER"
    const val TEXT = "COMMENT_CONTENT_BLACKLIST"
    const val CALL_AI = "COMMENT_FILTER_CALL_AI"
    const val AI = "COMMENT_FILTER_AI_ACCOUNTS"
    const val ADS = "COMMENT_FILTER_ADS"
    const val EMOJI = "COMMENT_FILTER_EMOJI_ONLY"
    const val NO_FACE = "COMMENT_FILTER_DEFAULT_AVATAR"
    const val ONLY_AT = "COMMENT_FILTER_ONLY_MENTIONS"
    const val ANY_AT = "COMMENT_FILTER_ANY_MENTIONS"
    const val LEVEL_ON = "COMMENT_LEVEL_FILTER"
    const val LEVEL = "COMMENT_MIN_LEVEL"
    const val WHITE_UID_ON = "COMMENT_ALLOW_UID"
    const val WHITE_UIDS = "COMMENT_UID_ALLOWLIST"
    const val ROOT = "COMMENT_ALLOW_ROOT"
    const val SUB = "COMMENT_ALLOW_REPLIES"
    const val UP = "COMMENT_ALLOW_UPLOADER"
    const val PIN = "COMMENT_ALLOW_PINNED"
    const val PICTURES = "COMMENT_ALLOW_PICTURES"
    const val LINK = "COMMENT_ALLOW_LINKS"
    const val LIKES = "COMMENT_ALLOW_LIKES_ABOVE"
    const val REPLIES = "COMMENT_ALLOW_REPLIES_ABOVE"

    private fun b(key: String, label: String, help: String) = Config.Field(key, label, false, 0, 0, help)
    private fun s(key: String, label: String, help: String) = Config.Field(key, label, "", 0, 0, help)
    private fun n(key: String, label: String, value: Int, min: Int, max: Int, help: String) = Config.Field(key, label, value, min, max, help)
    val groups = listOf(
        SettingsPages.Section("用户黑名单", listOf(
            b(UID_ON, "启用评论用户黑名单", "按作者 UID 精确匹配"),
            s(UIDS, "评论用户黑名单", "每行一个数字 UID，空行忽略；从用户个人空间地址可取得 UID"),
            b(NAME_ON, "启用昵称关键词过滤", "昵称命中任一关键词或正则即过滤"),
            s(NAMES, "昵称关键词黑名单", "每行一个关键词或 /正则/；忽略大小写、全半角；回车输入下一条"))),
        SettingsPages.Section("正文关键词", listOf(
            b(TEXT_ON, "启用评论内容过滤", "正文命中即过滤，支持 [笑哭] 等表情原文"),
            s(TEXT, "评论内容黑名单", "每行一个关键词或 /正则/；忽略大小写、全半角，正则支持跨行；回车输入下一条"))),
        SettingsPages.Section("评论类型", listOf(
            b(CALL_AI, "过滤召唤 AI 的评论", "按提及的 AI 账号 UID 判断，普通回复前缀不计"),
            b(AI, "过滤已知 AI 账号的评论", "匹配已知 AI 账号 UID，不判断文字来源"),
            b(ADS, "过滤带货评论", "识别带货链接与领券特征"),
            b(EMOJI, "过滤只有表情的评论", "识别 B 站及 Unicode 表情，保留图片与笔记"),
            b(ONLY_AT, "过滤只含 @其他用户的评论", "仅含提及时过滤，保留正文、图片与笔记"),
            b(ANY_AT, "过滤包含 @其他用户的评论", "过滤额外提及，普通回复前缀不计"),
            b(NO_FACE, "过滤默认头像非会员用户", "仅过滤明确的默认头像非会员，信息未知则保留"))),
        SettingsPages.Section("用户等级", listOf(
            b(LEVEL_ON, "启用用户等级过滤", "过滤低于指定等级的作者，等级未知则保留"),
            n(LEVEL, "最低保留等级", 0, 0, 6, "低于此值才过滤，等于时保留；0 不过滤任何已知等级"))),
        SettingsPages.Section("UID 白名单", listOf(
            b(WHITE_UID_ON, "启用用户 UID 白名单", "名单中的用户免受所有过滤"),
            s(WHITE_UIDS, "用户 UID 白名单", "每行一个数字 UID；命中的作者免过滤"))),
        SettingsPages.Section("免过滤条件", listOf(
            b(UP, "UP 主的评论免过滤", "按 UP 主 UID 识别，身份未知则不豁免"),
            b(PIN, "置顶评论免过滤", "保留置顶主评论，回复仍独立过滤"),
            b(ROOT, "一级评论免过滤", "保留主评论，内部回复仍独立过滤"),
            b(SUB, "二级评论免过滤", "保留回复，无法恢复已过滤的主评论"),
            b(PICTURES, "笔记／图片评论免过滤", "保留含图片或笔记标记的评论"),
            b(LINK, "含超链接的评论免过滤", "保留含链接的评论，不含搜索词跳转"),
            n(LIKES, "高赞评论免过滤", -1, -1, Int.MAX_VALUE, "赞数超过此值时免过滤；-1 关闭，等于阈值不豁免"),
            n(REPLIES, "高回复主评论免过滤", -1, -1, Int.MAX_VALUE, "主评论回复数超过此值时免过滤；-1 关闭，等于阈值不豁免")))
    )
    val keys = groups.flatMap { it.keys }.toSet()
    val parents = mapOf(UIDS to UID_ON, NAMES to NAME_ON, TEXT to TEXT_ON, LEVEL to LEVEL_ON, WHITE_UIDS to WHITE_UID_ON)
    val textKeys = setOf(UIDS, NAMES, TEXT, WHITE_UIDS)

    fun canonical(text: String) = text.lineSequence().map(String::trim).filter(String::isNotEmpty).distinct().joinToString("\n")
    fun normalized(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
    fun ids(text: String): Set<Long> = canonical(text).lineSequence().filter(String::isNotEmpty).mapIndexed { i, line ->
        require(line.all(Char::isDigit)) { "第 ${i + 1} 行必须是数字 UID" }
        line.toLongOrNull()?.takeIf { it > 0 } ?: throw IllegalArgumentException("第 ${i + 1} 行 UID 无效")
    }.toSet().also { require(it.size <= 1000) { "最多 1000 个 UID" } }

    fun patterns(text: String): List<Pattern> = canonical(text).lineSequence().filter(String::isNotEmpty).mapIndexed { i, raw ->
        val line = normalized(raw)
        val regex = line.length > 1 && line.startsWith('/') && line.endsWith('/')
        val source = if (regex) line.substring(1, line.length - 1) else Pattern.quote(line)
        require(source.isNotBlank()) { "第 ${i + 1} 行正则不能为空" }
        try { Pattern.compile(source, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.DOTALL) }
        catch (e: PatternSyntaxException) { throw IllegalArgumentException("第 ${i + 1} 行正则无效：${e.description}") }
    }.toList().also { require(it.size <= 500) { "最多 500 条关键词或正则" } }

    fun validate(config: Config) {
        ids(config.s(UIDS)); ids(config.s(WHITE_UIDS))
        patterns(config.s(NAMES)); patterns(config.s(TEXT))
    }
}
