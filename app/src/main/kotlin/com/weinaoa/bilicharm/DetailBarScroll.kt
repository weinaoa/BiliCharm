/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * Ignore layout/restored positions; follow only a touched detail list and its fling.
 */
class DetailBarScroll {
    private val progress: MainTabBarScroll = MainTabBarScroll()

    private var surface: Any? = null

    private var scrollUntil: Long = 0L

    fun bind(next: Any?) {
        if ((surface !== next)) {
            surface = next
            reset()
        }
    }

    fun touch(now: Long) {
        if ((surface != null)) {
            scrollUntil = (now + 1500)
        }
    }

    fun fraction(): Float {
        return progress.fraction()
    }

    internal fun hasRecentTouch(now: Long): Boolean = surface != null && scrollUntil != 0L && now <= scrollUntil

    fun scrolled(dy: Int, height: Int, atTop: Boolean, now: Long): Float =
        consume(dy.toFloat(), height, now) { atTop } ?: fraction()

    internal fun consume(pixels: Float, height: Int, now: Long, atTop: () -> Boolean): Float? {
        if (!pixels.isFinite() || pixels == 0f || !hasRecentTouch(now)) return null
        val result = progress.advance(pixels, height, atTop())
        touch(now)
        return result
    }

    fun pause() { scrollUntil = 0L }

    fun reset() {
        pause()
        progress.reset()
    }
}
