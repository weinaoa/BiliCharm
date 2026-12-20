/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.lang.reflect.Method

internal data class CommentAuthor(val nickname: String?, val level: Long?)

/** Reads only the reply author's account fields, never mentions, medals or parent-reply authors. */
internal class CommentAuthorReader(reply: Class<*>, private val nullableMembers: Boolean = false) {
    private class Access(val has: Method?, val get: Method, val hasBasic: Method?, val basic: Method?,
                         val name: Method, val level: Method, val mid: Method) {
        fun read(reply: Any): CommentAuthor? {
            if (has != null && has.invoke(reply) != true) return null
            var member = get.invoke(reply) ?: return null
            if (basic != null) {
                if (hasBasic != null && hasBasic.invoke(member) != true) return null
                member = basic.invoke(member) ?: return null
            }
            val nickname = (name.invoke(member) as? String)?.takeIf { it.isNotBlank() }
            // A missing/default member must not turn into a known level-zero account.
            val account = mid.invoke(member) as Long
            val accountLevel = (level.invoke(member) as Long).takeIf { account > 0 && it >= 0 }
            return CommentAuthor(nickname, accountLevel)
        }
    }

    private fun access(reply: Class<*>, suffix: String, modern: Boolean): Access? = try {
        val has = if (nullableMembers) null else reply.getMethod("has$suffix").also { require(it.returnType == Boolean::class.javaPrimitiveType) }
        val get = reply.getMethod("get$suffix")
        val basic = if (modern) get.returnType.getMethod("getBasic") else null
        val hasBasic = if (modern && has != null) get.returnType.getMethod("hasBasic") else null
        val type = basic?.returnType ?: get.returnType
        val name = type.getMethod("getName").also { require(it.returnType == String::class.java) }
        val level = type.getMethod("getLevel").also { require(it.returnType == Long::class.javaPrimitiveType) }
        val mid = type.getMethod("getMid").also { require(it.returnType == Long::class.javaPrimitiveType) }
        Access(has, get, hasBasic, basic, name, level, mid)
    } catch (_: ReflectiveOperationException) { null }
      catch (_: IllegalArgumentException) { null }

    private val modern = access(reply, "MemberV2", true)
    private val legacy = access(reply, "Member", false)
    val sources: Int get() = listOfNotNull(modern, legacy).size

    fun read(reply: Any): CommentAuthor? {
        val current = modern?.read(reply)
        val previous = if (current?.nickname == null || current.level == null) legacy?.read(reply) else null
        if (current == null) return previous
        return CommentAuthor(current.nickname ?: previous?.nickname, current.level ?: previous?.level)
    }
}
