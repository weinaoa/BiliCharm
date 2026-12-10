// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import kotlin.math.roundToInt

internal object MainBottomGeometry {
    data class Frame(val height: Int, val childY: Int)

    fun collapseFrame(height: Int, keepBottom: Int, progress: Float): Frame {
        val closedHeight = keepBottom.coerceIn(0, height)
        val t = progress.toDouble()
        return Frame(
            (height + (closedHeight - height) * t).roundToInt(),
            (closedHeight * t).roundToInt()
        )
    }

    fun consume(available: Int, gap: Int): Int = available.coerceIn(0, gap.coerceAtLeast(0))

    fun backgroundHeight(dimension: Int, measured: Int, inset: Int): Int {
        val height = dimension.takeIf { it > 0 } ?: measured
        if (height <= 0) return dimension
        return height + consume(inset, Int.MAX_VALUE - height)
    }
}
