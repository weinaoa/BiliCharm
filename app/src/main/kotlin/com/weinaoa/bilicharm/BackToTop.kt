// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import kotlin.math.roundToInt

/** Idle hides the overlay, but only reaching the top or changing lists resets the threshold. */
internal class BackToTop(private val threshold: Int) {
    private var owner: Any? = null
    private var distance = 0f

    fun canReveal(source: Any) = source === owner && distance >= threshold

    fun reset() {
        owner = null
        distance = 0f
    }

    fun moved(source: Any, dy: Float, atTop: Boolean, currentDepth: () -> Int = { 0 }): Boolean {
        if (atTop) {
            reset()
            return false
        }
        if (!dy.isFinite() || dy == 0f) return false
        if (source !== owner) {
            // A newly observed list may already have a restored scroll position.
            distance = maxOf(0f, dy, currentDepth().toFloat())
            owner = source
        } else if (distance < threshold) {
            distance = (distance + dy).coerceAtLeast(0f)
        }
        return distance >= threshold
    }

    companion object {
        const val KEY = "FLOATING_BACK_TO_TOP"
        const val X = "BACK_TO_TOP_X"
        const val Y = "BACK_TO_TOP_Y"
        const val IDLE_MS = 2000L
        const val RETURN_MS = 8000L
        val lazyTypes = listOf("LazyListState", "grid.LazyGridState")
        fun query(type: String) = "back to top $type scroll"

        fun position(start: Int, end: Int, percent: Int) =
            start + ((end - start) * (percent.coerceIn(0, 100) / 100f)).roundToInt()
    }
}

/** The down arrow belongs only to the list which supplied this one-shot action. */
internal class ScrollReturn {
    private var owner: Any? = null
    private var restore: (() -> Boolean)? = null

    fun remember(source: Any, action: (() -> Boolean)?) {
        owner = if (action == null) null else source
        restore = action
    }

    fun available(source: Any) = owner === source && restore != null

    fun consume(source: Any): Boolean {
        val action = restore.takeIf { owner === source }
        clear()
        return action?.invoke() == true
    }

    fun clear() {
        owner = null
        restore = null
    }
}
