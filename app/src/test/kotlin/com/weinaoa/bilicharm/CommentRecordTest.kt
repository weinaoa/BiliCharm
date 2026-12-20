/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object CommentRecordTest {
    data class Content(val text: String, val ats: Map<String, Long> = emptyMap(), val images: Int = 0) {
        fun getMessage() = text
        fun getAtNameToMidMap() = ats
        fun getEmotesMap() = mapOf("[笑哭]" to Any())
        fun getUrlsMap() = mapOf("https://example.com" to Any())
        fun getPicturesCount() = images
    }
    class Member(private val name: String, private val level: Long, private val mid: Long = 42,
                 private val face: String = "https://i0.hdslb.com/bfs/face/noface.jpg", private val vip: Long = 0) {
        fun getName() = name
        fun getLevel() = level
        fun getMid() = mid
        fun getFace() = face
        fun getVipStatus() = vip
    }
    class MemberV2(private val basic: Member?) {
        fun hasBasic() = basic != null
        fun getBasic() = basic ?: Member("", 0, 0)
    }
    class Parent { fun getName() = "父作者" }
    class Control(private val pin: Boolean = false, private val note: Boolean = false) {
        fun getIsUpTop() = pin
        fun getIsNoteV2() = note
    }
    data class Reply(val data: Content = Content("正文"), val votes: Long = 10, val children: List<Reply> = emptyList(),
                     val legacy: Member? = Member("用户", 3), val modern: MemberV2? = null,
                     val account: Long = 42, val control: Control = Control()) {
        fun getContent() = data
        fun getLike() = votes
        fun getMid() = account
        fun getCount() = 7L
        fun getParentReplyMember() = Parent()
        fun getReplyControl() = control
        fun hasMember() = legacy != null
        fun getMember() = legacy ?: Member("", 0, 0)
        fun hasMemberV2() = modern != null
        fun getMemberV2() = modern ?: MemberV2(null)
        fun getRepliesList() = children
        fun toBuilder() = Builder(this)
        class Builder(private val original: Reply) {
            private val children = original.children.toMutableList()
            fun clearReplies() { children.clear() }
            fun addAllReplies(items: Iterable<Reply>) { children.addAll(items) }
            fun build() = original.copy(children = children.toList())
        }
        companion object { @JvmStatic fun newBuilder() = Builder(Reply()) }
    }
    class Subject { fun getUpMid() = 42L }
    data class Response(val replies: List<Reply> = emptyList(), val top: List<Reply> = emptyList(), val contextRoot: Reply? = null,
                        val pinnedReply: Reply? = null, val cursor: String = "next-page", val count: Long = 100) {
        fun getSubjectControl() = Subject()
        fun getRepliesList() = replies
        fun getTopRepliesList() = top
        fun getRoot() = contextRoot
        fun hasRoot() = contextRoot != null
        fun getUpTop() = pinnedReply
        fun hasUpTop() = pinnedReply != null
        fun toBuilder() = Builder(this)
        class Builder(private val original: Response) {
            private val replies = original.replies.toMutableList()
            private val top = original.top.toMutableList()
            private var root = original.contextRoot
            private var pin = original.pinnedReply
            fun clearReplies() { replies.clear() }
            fun addAllReplies(items: Iterable<Reply>) { replies.addAll(items) }
            fun clearTopReplies() { top.clear() }
            fun addAllTopReplies(items: Iterable<Reply>) { top.addAll(items) }
            fun clearRoot() { root = null }
            fun setRoot(value: Reply) { root = value }
            fun clearUpTop() { pin = null }
            fun setUpTop(value: Reply) { pin = value }
            fun build() = original.copy(replies = replies.toList(), top = top.toList(), contextRoot = root, pinnedReply = pin)
        }
        companion object { @JvmStatic fun newBuilder() = Builder(Response()) }
    }
    class NullableMember(val basic: Member?)
    class KotlinContent(val atNameToMid: Map<String, Long>, val emotes: Map<String, Any>,
                        val urls: Map<String, Any>, val pictures: List<Any>)
    class KotlinReply(val memberV2: NullableMember?, val member: Member? = null) {
        val mid = 42L
        val content = KotlinContent(mapOf("Alice" to 21L), mapOf("[笑哭]" to 1),
            mapOf("https://example.com" to 1), listOf(1))
    }
    class Bare
    @JvmStatic fun main(args: Array<String>) {
        val type = KotlinReply::class.java
        val nullable = CommentAuthorReader(type, nullableMembers = true)
        check(nullable.sources == 2 && CommentAuthorReader(type).sources == 0)
        check(nullable.read(KotlinReply(NullableMember(null))) == null)
        check(nullable.read(KotlinReply(null, Member("旧", 3))) == CommentAuthor("旧", 3))
        val reply = KotlinReply(NullableMember(Member("新", 5)))
        val compose = CommentRecordReader(type).read(reply, "64K", 5, nullable.read(reply), true, true, 42)
        check(compose.author == CommentAuthor("新", 5) && compose.uid == 42L && compose.pinned && compose.uploader)
        check(compose.pictures && compose.mentions["Alice"] == 21L && "[笑哭]" in compose.emotes)
        check("https://example.com" in compose.links)
        val authors = CommentAuthorReader(Reply::class.java)
        check(authors.sources == 2)
        check(authors.read(Reply()) == CommentAuthor("用户", 3))
        check(authors.read(Reply(modern = MemberV2(Member("新名", 6)))) == CommentAuthor("新名", 6))
        check(authors.read(Reply(modern = MemberV2(null))) == CommentAuthor("用户", 3))
        check(authors.read(Reply(legacy = null)) == null)
        check(authors.read(Reply(legacy = Member("", 0, 0))) == CommentAuthor(null, null))
        check(authors.read(Reply(legacy = Member("零级", 0))) == CommentAuthor("零级", 0))
        val reader = CommentRecordReader(Reply::class.java)
        val sample = Reply(data = Content("回复 @父作者 : @同伴", mapOf("父作者" to 1L, "同伴" to 2L, "无效" to 0L), 1), control = Control(true, true))
        val record = reader.read(sample, sample.data.text, 10, authors.read(sample), true, false, 42)
        check(record.uid == 42L && record.replyCount == 7L && record.root && record.pinned && record.uploader)
        check(record.pictures && record.note && record.replyTo == "父作者")
        check(record.mentions == mapOf("父作者" to 1L, "同伴" to 2L))
        check(record.links == setOf("https://example.com") && record.emotes == setOf("[笑哭]"))
        check(record.defaultAvatarNonVip == true)
        fun avatar(member: Member?) = reader.read(Reply(legacy = member), "", 0, null, false, false, null).defaultAvatarNonVip
        check(avatar(null) == null && avatar(Member("", 0, 0)) == null)
        check(avatar(Member("", 1, face = "")) == null)
        check(avatar(Member("", 1, vip = 1)) == false)
        check(avatar(Member("", 1, face = "https://x/custom.jpg")) == false)
        check(avatar(Member("", 1, face = "https://x/noface.jpg?v=1")) == true)
        val bare = CommentRecordReader(Bare::class.java).read(Bare(), "", 0, null, false, false, null)
        check(bare.uid == null && bare.replyCount == null && bare.defaultAvatarNonVip == null && !bare.pinned && !bare.uploader)
        val cfg = Config().with(CommentFilter.ENABLED, true).with(CommentFilterOptions.TEXT_ON, true).with(CommentFilterOptions.TEXT, "广告")
        val adapter = CommentFilterAdapter(Reply::class.java, listOf(Response::class.java))
        val blocked = Reply(Content("广告"))
        val kept = Reply(Content("正常"))
        val parent = kept.copy(children = listOf(blocked, kept))
        val source = Response(listOf(blocked, kept, parent), listOf(blocked), parent, blocked)
        val result = adapter.apply(source, CommentFilter(cfg))
        val out = result.value as Response
        check(result.removed == 5 && out.replies.size == 2 && out.top.isEmpty() && out.pinnedReply == null)
        check(out.replies[0] === kept && out.replies[1].children.single() === kept)
        check(out.contextRoot!!.children.single() === kept && out.cursor == source.cursor && out.count == source.count)
        check(source.replies.size == 3 && source.top.size == 1 && parent.children.size == 2)
        check(adapter.apply(out, CommentFilter(cfg)).value === out)
        check(adapter.apply(source, CommentFilter(Config())).value === source)
        check(adapter.apply(null, CommentFilter(cfg)).value == null)
        val other = Any(); check(adapter.apply(other, CommentFilter(cfg)).value === other)
        val pinned = adapter.apply(source, CommentFilter(cfg.with(CommentFilterOptions.PIN, true))).value as Response
        check(pinned.top.single() === blocked && pinned.pinnedReply === blocked && pinned.replies.size == 2)
        val roots = adapter.apply(source, CommentFilter(cfg.with(CommentFilterOptions.ROOT, true))).value as Response
        check(roots.replies.size == 3 && roots.replies[2].children.size == 1)
        val subs = adapter.apply(source, CommentFilter(cfg.with(CommentFilterOptions.SUB, true))).value as Response
        check(subs.replies.size == 2 && subs.replies[1].children.size == 2)
        val up = adapter.apply(source, CommentFilter(cfg.with(CommentFilterOptions.UP, true)))
        check(up.value === source)
        val onlyUid = Config().with(CommentFilter.ENABLED, true).with(CommentFilterOptions.UID_ON, true).with(CommentFilterOptions.UIDS, "42")
        val empty = adapter.apply(Response(listOf(blocked)), CommentFilter(onlyUid)).value as Response
        check(empty.replies.isEmpty() && empty.cursor == "next-page")
        // Direct-open root stays as navigation context even when it matches; its children are filtered.
        val direct = adapter.apply(Response(contextRoot = blocked.copy(children = listOf(blocked))), CommentFilter(cfg)).value as Response
        check(direct.contextRoot != null && direct.contextRoot.children.isEmpty())
        println("Comment native adapter: optional metadata, legacy/v2 identities, avatar certainty, copy-on-write, pinned/uploader/root/reply exemptions, context and pagination passed")
    }
}
