/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Fixed rank-row placement. Never search for a different row or float over the player. */
internal object LiveMedalPlacement {
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun place(
        more: Box, leftLimit: Int, width: Int, gap: Int,
        moreHidden: Boolean = false, rightLimit: Int = Int.MAX_VALUE
    ): Box? {
        if (width <= 0 || gap < 0 || leftLimit < 0 || more.right <= more.left || more.bottom <= more.top) return null
        val right = minOf(if (moreHidden) more.right else more.left, rightLimit).toLong() - gap
        val left = right - width
        if (left < leftLimit) return null
        return Box(left.toInt(), more.top, right.toInt(), more.bottom)
    }
}
