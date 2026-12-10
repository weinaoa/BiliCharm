/* SPDX-License-Identifier: GPL-3.0-or-later
 * Style mapping ported from BiliRoaming's hook/JsonHook.kt (7c792dc8).
 * Copyright (c) BiliRoaming authors and contributors. See LICENSE for the GPLv3 text.
 */
package com.weinaoa.bilicharm

import java.lang.reflect.Modifier

internal object MinePageStyle {
    const val KEY = "MINE_PAGE_STYLE"
    val modes = listOf("original", "button", "list")
    val labels = listOf("跟随原样式", "按钮", "列表")

    fun sectionStyle(mode: String): Int? = when (mode) {
        "button" -> 1
        "list" -> 2
        else -> null
    }

    fun label(mode: String): String = labels[modes.indexOf(mode).coerceAtLeast(0)]
}

/** Only the service groups' presentation flag changes; native items and routes stay intact. */
internal class MinePageStyleAdapter(
    private val mineType: Class<*>,
    private val groupType: Class<*>,
    private val responseType: Class<*>
) {
    private val sections = mineType.getField("sectionListV2").also {
        require(List::class.java.isAssignableFrom(it.type) && !Modifier.isStatic(it.modifiers))
    }
    private val style = groupType.getField("style").also {
        require(it.type == Int::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) &&
            !Modifier.isFinal(it.modifiers))
    }
    private val data = responseType.getField("data").also {
        require(it.type == Any::class.java && !Modifier.isStatic(it.modifiers))
    }

    fun apply(result: Any?, mode: String): Int {
        val targetStyle = MinePageStyle.sectionStyle(mode) ?: return 0
        val mine = if (responseType.isInstance(result)) data.get(result) else result
        if (!mineType.isInstance(mine)) return 0
        val groups = sections.get(mine) as? List<*> ?: return 0
        var changed = 0
        for (group in groups) {
            if (!groupType.isInstance(group) || style.getInt(group) == targetStyle) continue
            style.setInt(group, targetStyle)
            changed++
        }
        return changed
    }
}
