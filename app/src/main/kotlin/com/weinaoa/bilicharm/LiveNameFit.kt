// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal object LiveNameFit {
    const val MARQUEE = "LIVE_ANCHOR_MARQUEE"

    fun needed(config: Config) = config.b(MARQUEE) ||
        LiveComponent.FANS.hidden(config) || LiveComponent.VOYAGE.hidden(config)

    fun matches(short: String, full: String): Boolean {
        val prefix = when {
            short.endsWith("...") -> short.dropLast(3)
            short.endsWith('…') -> short.dropLast(1)
            else -> return false
        }
        return prefix.isNotBlank() && full != short && full.length > prefix.length &&
            full.startsWith(prefix) && full.none { it.isISOControl() }
    }

    // The avatar's touch target may overlap the first few pixels of the existing name.
    // Only a control extending beyond its original right edge can block expansion.
    fun boundary(right: Int, nameEnd: Int, otherLeft: Int, otherRight: Int) =
        if (otherRight > nameEnd) minOf(right, otherLeft) else right

    fun width(left: Int, original: Int, right: Int, gap: Int, hidden: List<Int>, marquee: Boolean = false): Int? {
        if (left < 0 || original <= 0 || right <= left || gap < 0) return null
        val expanded = right - left - gap
        if (expanded > original && hidden.any { it in left until right }) return expanded
        return original.takeIf { marquee && it <= right - left }
    }

    class Loop(textWidth: Float, em: Float) {
        val period = textWidth + 3 * em
        private val speed = 2.0 * em / 1000
        fun offset(elapsedMs: Long) = (elapsedMs * speed % period).toFloat()
    }
}
