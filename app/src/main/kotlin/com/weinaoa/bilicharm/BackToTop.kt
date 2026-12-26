// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import kotlin.math.roundToInt

/** Only consumed vertical distance counts. A new page must earn its own threshold. */
internal class BackToTop(private val threshold: Int) {
    private var owner: Any? = null
    private var distance = 0f

    fun moved(source: Any, dy: Float, atTop: Boolean): Boolean {
        if (source !== owner || atTop) {
            owner = source
            distance = 0f
        }
        if (atTop || !dy.isFinite()) return false
        distance = (distance + dy).coerceAtLeast(0f)
        return dy > 0 && distance >= threshold
    }

    companion object {
        const val KEY = "FLOATING_BACK_TO_TOP"
        const val X = "BACK_TO_TOP_X"
        const val Y = "BACK_TO_TOP_Y"
        const val IDLE_MS = 1600L
        val lazyTypes = listOf("LazyListState", "grid.LazyGridState")
        fun query(type: String) = "back to top $type scroll"

        fun position(start: Int, end: Int, percent: Int) =
            start + ((end - start) * (percent.coerceIn(0, 100) / 100f)).roundToInt()
    }
}
