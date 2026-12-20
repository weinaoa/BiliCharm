/* SPDX-License-Identifier: GPL-3.0-or-later
 * Categories and exemption model reference festoney8/bilibili-cleaner (MIT).
 */
package com.weinaoa.bilicharm

/** Independent filters, ORed after all enabled exemptions have been checked. */
internal class CommentFilter(private val config: Config) {
    private val ids = CommentFilterOptions.ids(config.s(CommentFilterOptions.UIDS))
    private val allowed = CommentFilterOptions.ids(config.s(CommentFilterOptions.WHITE_UIDS))
    private val names = CommentFilterOptions.patterns(config.s(CommentFilterOptions.NAMES))
    private val texts = CommentFilterOptions.patterns(config.s(CommentFilterOptions.TEXT))
    private fun on(key: String) = config.b(key)
    val allowUploader = on(CommentFilterOptions.UP)
    val active = on(ENABLED) && (
        (on(CommentFilterOptions.UID_ON) && ids.isNotEmpty()) ||
        (on(CommentFilterOptions.NAME_ON) && names.isNotEmpty()) ||
        (on(CommentFilterOptions.TEXT_ON) && texts.isNotEmpty()) ||
        (on(CommentFilterOptions.LEVEL_ON) && config.n(CommentFilterOptions.LEVEL) > 0) ||
        types.any(::on))

    fun blocks(c: CommentRecord): Boolean {
        if (!active || exempt(c)) return false
        if (on(CommentFilterOptions.UID_ON) && c.uid in ids) return true
        if (on(CommentFilterOptions.NAME_ON) && c.author?.nickname?.let { name ->
                val text = CommentFilterOptions.normalized(name); names.any { it.matcher(text).find() }
            } == true) return true
        if (on(CommentFilterOptions.TEXT_ON)) {
            val text = CommentFilterOptions.normalized(c.message)
            if (texts.any { it.matcher(text).find() }) return true
        }
        if (on(CommentFilterOptions.LEVEL_ON) && c.author?.level?.let { it >= 0 && it < config.n(CommentFilterOptions.LEVEL) } == true) return true
        return (on(CommentFilterOptions.CALL_AI) && CommentKinds.mentions(c).values.any { it in CommentKinds.aiUids }) ||
            (on(CommentFilterOptions.AI) && c.uid in CommentKinds.aiUids) ||
            (on(CommentFilterOptions.ADS) && CommentKinds.advertising(c)) ||
            (on(CommentFilterOptions.EMOJI) && CommentKinds.emojiOnly(c)) ||
            (on(CommentFilterOptions.NO_FACE) && c.defaultAvatarNonVip == true) ||
            (on(CommentFilterOptions.ONLY_AT) && CommentKinds.onlyMentions(c)) ||
            (on(CommentFilterOptions.ANY_AT) && CommentKinds.mentions(c).isNotEmpty())
    }

    private fun exempt(c: CommentRecord): Boolean =
        (on(CommentFilterOptions.WHITE_UID_ON) && c.uid in allowed) ||
        (on(CommentFilterOptions.ROOT) && c.root) || (on(CommentFilterOptions.SUB) && !c.root) ||
        (allowUploader && c.uploader) || (on(CommentFilterOptions.PIN) && c.pinned) ||
        (on(CommentFilterOptions.PICTURES) && (c.pictures || c.note)) ||
        (on(CommentFilterOptions.LINK) && CommentKinds.hasLink(c)) ||
        (config.n(CommentFilterOptions.LIKES).let { it >= 0 && c.likes > it.toLong() }) ||
        (c.root && config.n(CommentFilterOptions.REPLIES).let { it >= 0 && c.replyCount != null && c.replyCount > it.toLong() })

    companion object {
        const val ENABLED = "COMMENT_FILTER_ENABLED"
        private val types = listOf(CommentFilterOptions.CALL_AI, CommentFilterOptions.AI, CommentFilterOptions.ADS,
            CommentFilterOptions.EMOJI, CommentFilterOptions.NO_FACE, CommentFilterOptions.ONLY_AT, CommentFilterOptions.ANY_AT)
        val keys = CommentFilterOptions.keys + ENABLED
        fun disabled(config: Config, key: String): Boolean = key != ENABLED && key in keys &&
            (!config.b(ENABLED) || CommentFilterOptions.parents[key]?.let { !config.b(it) } == true)
    }
}

