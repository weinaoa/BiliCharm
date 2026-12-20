// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

/** The Kotlin response models expose plain lists, without Java protobuf builders.
 * Filter only reply lists. Leave mixed cards, the thread root and pagination untouched. */
internal class ComposeCommentFilter private constructor(private val reply: Class<*>) {
    private val records = CommentRecordReader(reply)
    private val authors = CommentAuthorReader(reply, nullableMembers = true)
    private val content = reply.getMethod("getContent")
    private val text = content.returnType.getMethod("getMessage")
    private val likes = reply.getMethod("getLike")
    private val root = reply.getMethod("getRoot")
    private val owners = WeakHashMap<Any, Long>()
    private val reports = AtomicInteger()

    init {
        require(text.returnType == String::class.java && likes.returnType == Long::class.javaPrimitiveType)
        require(root.returnType == Long::class.javaPrimitiveType && authors.sources > 0)
    }

    private class Subject(type: Class<*>) {
        private val control = type.getMethod("getSubjectControl")
        private val upMid = control.returnType.getMethod("getUpMid")
        init { require(upMid.returnType == Long::class.javaPrimitiveType) }
        fun uploader(response: Any): Long? =
            control.invoke(response)?.let { upMid.invoke(it) as? Long }?.takeIf { it > 0 }
    }

    // Opening a thread creates a fresh root, unrelated to the main-list instance.
    // Associate it with the detail response before the host reads its children.
    private fun attachDetail(type: Class<*>, filter: () -> CommentFilter) {
        val getter = type.getDeclaredMethod("getRoot")
        require(getter.returnType == reply)
        val subject = Subject(type)
        HookRuntime.hookMethod(getter, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val value = param.result ?: return
                val rules = filter()
                if (!rules.active || !rules.allowUploader) return
                val uid = subject.uploader(param.thisObject ?: return) ?: return
                synchronized(owners) { owners[value] = uid }
            }
        })
    }

    private fun attach(type: Class<*>, name: String, filter: () -> CommentFilter): MethodHook.Unhook {
        val getter = type.getDeclaredMethod(name)
        require(getter.returnType == List::class.java)
        val children = type == reply
        val subject = if (children) null else Subject(type)
        return HookRuntime.hookMethod(getter, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val list = param.result as? List<*> ?: return
                if (list.isEmpty() || !reply.isInstance(list.first())) return
                val rules = filter()
                if (!rules.active) return
                val owner = param.thisObject ?: return
                val uid = when {
                    !rules.allowUploader -> null
                    children -> synchronized(owners) { owners[owner] }
                    else -> subject?.uploader(owner)
                }
                val kept = list.filterNot { item ->
                    if (!reply.isInstance(item)) return@filterNot false
                    val value = checkNotNull(item)
                    val body = content.invoke(value) ?: return@filterNot false
                    val primary = !children && root.invoke(value) == 0L
                    val record = records.read(value, text.invoke(body) as? String ?: "",
                        likes.invoke(value) as Long, authors.read(value), primary, name == "getTopReplies", uid)
                    val blocked = rules.blocks(record)
                    if (!blocked && uid != null && (record.replyCount ?: 0) > 0) {
                        synchronized(owners) { owners[value] = uid }
                    }
                    blocked
                }
                if (kept.size != list.size) {
                    param.setResult(kept)
                    FeatureProbe.FILTER.applied()
                    if (reports.getAndIncrement() < 20) {
                        HookRuntime.log("COMMENT_FILTER_APPLIED type=${type.simpleName}.$name removed=${list.size - kept.size}")
                    }
                }
            }
        })
    }

    companion object {
        fun install(loader: ClassLoader, prefix: String, filter: () -> CommentFilter) {
            val reply = loader.loadClass(prefix + "KReplyInfo")
            val adapter = ComposeCommentFilter(reply)
            val main = loader.loadClass(prefix + "KMainListReply")
            val hooks = mutableListOf<MethodHook.Unhook>()
            try {
                hooks += adapter.attach(main, "getReplies", filter)
                hooks += adapter.attach(main, "getTopReplies", filter)
                hooks += adapter.attach(reply, "getReplies", filter)
            } catch (failure: Throwable) {
                hooks.forEach { it.unhook() }
                throw failure
            }
            runCatching { adapter.attachDetail(loader.loadClass(prefix + "KDetailListReply"), filter) }
                .onFailure { HookRuntime.log("COMMENT_FILTER_DETAIL_UNAVAILABLE: $it") }
            runCatching { adapter.attach(loader.loadClass(prefix + "KDialogListReply"), "getReplies", filter) }
                .onFailure { HookRuntime.log("COMMENT_FILTER_DIALOG_UNAVAILABLE: $it") }
            HookRuntime.log("COMMENT_FILTER_COMPOSE_READY")
        }
    }
}
