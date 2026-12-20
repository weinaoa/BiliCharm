/* SPDX-License-Identifier: GPL-3.0-or-later
 * Mention/reply-prefix and comment-type handling references festoney8/bilibili-cleaner,
 * MIT, commit 851470b7fab732e4a456bce9030dd350a5385341.
 */
package com.weinaoa.bilicharm

import java.lang.reflect.Method

internal data class CommentRecord(
    val message: String, val likes: Long, val author: CommentAuthor? = null, val uid: Long? = null,
    val replyCount: Long? = null, val root: Boolean = true, val pinned: Boolean = false,
    val uploader: Boolean = false, val pictures: Boolean = false, val note: Boolean = false,
    val links: Set<String> = emptySet(), val mentions: Map<String, Long> = emptyMap(),
    val replyTo: String? = null, val emotes: Set<String> = emptySet(), val defaultAvatarNonVip: Boolean? = null
)

/** Cached, optional host accessors. Unavailable metadata never becomes a positive match. */
internal class CommentRecordReader(private val reply: Class<*>) {
    private fun method(type: Class<*>, name: String): Method? = type.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
    private val content = method(reply, "getContent")
    private val contentType = content?.returnType
    private val ctrl = method(reply, "getReplyControl")
    private val ctrlType = ctrl?.returnType
    private val mid = method(reply, "getMid")
    private val count = method(reply, "getCount")
    private val at = contentType?.let { method(it, "getAtNameToMidMap") ?: method(it, "getAtNameToMid") }
    private val emotes = contentType?.let { method(it, "getEmotesMap") ?: method(it, "getEmotes") }
    private val urls = contentType?.let { method(it, "getUrlsMap") ?: method(it, "getUrls") }
    private val pictures = contentType?.let { method(it, "getPicturesCount") ?: method(it, "getPictures") }
    private val parent = method(reply, "getParentReplyMember")
    private val parentName = parent?.returnType?.let { method(it, "getName") }
    private val flags = listOf("getIsUpTop", "getIsAdminTop", "getIsVoteTop", "getIsNote", "getIsNoteV2")
        .associateWith { name -> ctrlType?.let { method(it, name) } }
    private val hasMember = method(reply, "hasMember")
    private val member = method(reply, "getMember")
    private val memberMid = member?.returnType?.let { method(it, "getMid") }
    private val face = member?.returnType?.let { method(it, "getFace") }
    private val vip = member?.returnType?.let { method(it, "getVipStatus") }

    fun read(value: Any, message: String, likes: Long, author: CommentAuthor?, primary: Boolean, pinned: Boolean, upMid: Long?): CommentRecord {
        val data = content?.invoke(value)
        val control = ctrl?.invoke(value)
        fun flag(name: String) = control != null && flags[name]?.invoke(control) == true
        val uid = (mid?.invoke(value) as? Number)?.toLong()?.takeIf { it > 0 }
        val mentions = if (data == null) emptyMap() else (at?.invoke(data) as? Map<*, *>).orEmpty().entries.mapNotNull { (key, id) ->
            val name = (key as? String)?.trim()?.takeIf(String::isNotEmpty)
            val number = (id as? Number)?.toLong()?.takeIf { it > 0 }
            if (name == null || number == null) null else name to number
        }.toMap()
        val linkKeys = if (data == null) emptySet() else (urls?.invoke(data) as? Map<*, *>).orEmpty().keys.filterIsInstance<String>().toSet()
        val emoteKeys = if (data == null) emptySet() else (emotes?.invoke(data) as? Map<*, *>).orEmpty().keys.filterIsInstance<String>().toSet()
        val legacy = if (hasMember == null || hasMember.invoke(value) == true) member?.invoke(value) else null
        val defaultAvatar = if (legacy != null && (memberMid?.invoke(legacy) as? Number)?.toLong()?.let { it > 0 } == true) {
            val uri = (face?.invoke(legacy) as? String)?.takeIf(String::isNotBlank)
            val status = (vip?.invoke(legacy) as? Number)?.toLong()
            if (uri == null || status == null) null else uri.substringBefore('?').substringBefore('#').endsWith("/noface.jpg", true) && status == 0L
        } else null
        val hasPictures = when (val photos = data?.let { pictures?.invoke(it) }) {
            is Number -> photos.toInt() > 0
            is Collection<*> -> photos.isNotEmpty()
            else -> false
        }
        return CommentRecord(message, likes, author, uid, (count?.invoke(value) as? Number)?.toLong(), primary,
            pinned || flag("getIsUpTop") || flag("getIsAdminTop") || flag("getIsVoteTop"),
            uid != null && upMid != null && uid == upMid,
            hasPictures,
            flag("getIsNote") || flag("getIsNoteV2"), linkKeys, mentions,
            if (parentName != null) parent?.invoke(value)?.let { (parentName.invoke(it) as? String)?.takeIf(String::isNotBlank) } else null,
            emoteKeys, defaultAvatar)
    }
}
