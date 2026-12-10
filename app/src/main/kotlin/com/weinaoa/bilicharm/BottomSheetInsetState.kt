/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

internal class BottomSheetInsetState {
    private var assigned: Int? = null
    private var added = 0
    val captured: Boolean get() = assigned != null

    fun restore(current: Int): Int = if (assigned == current) current - added else current

    fun apply(current: Int, inset: Int): Int {
        val native = restore(current)
        added = inset.coerceAtLeast(0)
        val result = native + added
        assigned = result
        return result
    }
}
