/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.lang.reflect.Method

/** Copies native protobuf messages. Pagination, ordering and non-comment cards stay native. */
internal class CommentFilterAdapter(
    private val replyType: Class<*>, responseTypes: List<Class<*>>
) {
    data class Result(val value: Any?, val removed: Int)
    private data class Repeated(val get: Method, val clear: Method, val add: Method, val pinned: Boolean)
    private data class Single(val get: Method, val has: Method, val clear: Method, val set: Method, val context: Boolean)
    private class Shape(type: Class<*>, reply: Class<*>) {
        val children = type == reply
        val subPage = type.simpleName == "DialogListReply"
        private val subject = type.methods.firstOrNull { it.name == "getSubjectControl" && it.parameterCount == 0 }
        private val up = subject?.returnType?.methods?.firstOrNull { it.name == "getUpMid" && it.parameterCount == 0 }
        fun uploader(value: Any): Long? = subject?.invoke(value)?.let { (up?.invoke(it) as? Number)?.toLong()?.takeIf { id -> id > 0 } }
        val copy: Method = type.getMethod("toBuilder")
        private val builder = type.getMethod("newBuilder").returnType
        val build: Method = builder.getMethod("build")
        val repeated = listOf("Replies", "TopReplies").mapNotNull { name ->
            val get = type.methods.singleOrNull { it.name == "get${name}List" && it.parameterCount == 0 }
                ?: return@mapNotNull null
            require(List::class.java.isAssignableFrom(get.returnType))
            Repeated(get, builder.getMethod("clear$name"), builder.getMethod("addAll$name", Iterable::class.java), name == "TopReplies")
        }
        val single = listOf("UpTop", "AdminTop", "VoteTop", "Root").mapNotNull { name ->
            val get = type.methods.singleOrNull { it.name == "get$name" && it.parameterCount == 0 && it.returnType == reply }
                ?: return@mapNotNull null
            Single(get, type.getMethod("has$name"), builder.getMethod("clear$name"),
                builder.getMethod("set$name", reply), name == "Root")
        }
    }
    private val content = replyType.getMethod("getContent")
    private val message = content.returnType.getMethod("getMessage").also { require(it.returnType == String::class.java) }
    private val like = replyType.getMethod("getLike").also { require(it.returnType == Long::class.javaPrimitiveType) }
    private val authors = CommentAuthorReader(replyType)
    private val records = CommentRecordReader(replyType)
    val authorSources: Int get() = authors.sources
    private val shapes = (responseTypes + replyType).associateWith { Shape(it, replyType) }

    fun apply(value: Any?, filter: CommentFilter): Result {
        if (value == null || !filter.active || value.javaClass !in shapes || replyType.isInstance(value)) return Result(value, 0)
        return rewrite(value, filter, false, 0, true, false, shapes.getValue(value.javaClass).uploader(value))
    }

    private fun rewrite(value: Any, filter: CommentFilter, canRemove: Boolean, depth: Int,
                        primary: Boolean, pinned: Boolean, upMid: Long?): Result {
        // Native replies are normally two levels deep. Guard against corrupt cyclic fixtures / caches.
        if (depth > 32) return Result(value, 0)
        if (canRemove && replyType.isInstance(value) &&
            filter.blocks(records.read(value, message.invoke(content.invoke(value)) as String, like.invoke(value) as Long,
                authors.read(value), primary, pinned, upMid))) {
            return Result(null, 1)
        }
        val shape = shapes.getValue(value.javaClass)
        var builder: Any? = null
        fun copy(): Any = builder ?: shape.copy.invoke(value).also { builder = it }
        var removed = 0
        for (field in shape.repeated) {
            val original = field.get.invoke(value) as List<*>
            val next = ArrayList<Any?>(original.size)
            var changed = false
            for (item in original) {
                val result = if (replyType.isInstance(item)) rewrite(item!!, filter, true, depth + 1,
                    !shape.children && !shape.subPage, field.pinned, upMid) else Result(item, 0)
                removed += result.removed
                if (result.value !== item) changed = true
                if (result.value != null) next += result.value
            }
            if (changed) { field.clear.invoke(copy()); field.add.invoke(copy(), next) }
        }
        for (field in shape.single) {
            if (field.has.invoke(value) != true) continue
            val original = field.get.invoke(value)
            // A directly opened thread needs its root as navigation context; its replies are filtered.
            val result = rewrite(original, filter, !field.context, depth + 1, true, !field.context, upMid)
            removed += result.removed
            if (result.value !== original) {
                if (result.value == null) field.clear.invoke(copy()) else field.set.invoke(copy(), result.value)
            }
        }
        return Result(if (builder == null) value else shape.build.invoke(builder), removed)
    }
}
