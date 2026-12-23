// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** Both edges are expressed relative to the same window origin. */
internal fun remainingTopInset(safeTop: Int, containerTop: Int): Int =
    (safeTop - containerTop.coerceAtLeast(0)).coerceAtLeast(0)

internal object PlayerTipGeometry {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)
    data class Position(val left: Int, val top: Int)

    fun place(player: Bounds, window: Bounds, statusBottom: Int, cutouts: List<Bounds>,
              width: Int, height: Int, gap: Int): Position? {
        if (width < 1 || height < 1 || gap < 0) return null

        // Limits for the top-left corner, in screen coordinates.
        val minX = maxOf(window.left, player.left).toLong()
        val maxX = minOf(window.right, player.right).toLong() - width
        if (minX > maxX) return null
        val centerLeft = minX + (maxX - minX) / 2

        val lastTop = minOf(window.bottom, player.bottom).toLong() - gap - height
        val origin = maxOf(window.top, player.top)
        var top = origin.toLong() + remainingTopInset(statusBottom - window.top, origin - window.top) + gap
        while (top <= lastTop) {
            // Include the gap above the tip. A camera can extend past the status
            // bar into this gap even when it does not cover the text itself.
            val collision = cutouts.asSequence().filter {
                it.left < centerLeft + width && centerLeft < it.right &&
                    it.top < top + height && top - gap < it.bottom
            }.minByOrNull { it.top } ?: return Position(centerLeft.toInt(), top.toInt())
            top = collision.bottom.toLong() + gap
        }
        return null
    }
}
