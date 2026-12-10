/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

internal object LiveGesturePolicy {
    fun blockRoomSwipe(config: Config) = config.b("LIVE_DISABLE_VERTICAL_SWIPE")

    fun allowed(config: Config, width: Int, height: Int, mode: String, living: Boolean,
                active: Boolean, playerWidth: Int = 0, playerHeight: Int = 0): Boolean =
        config.b("FULLSCREEN_GESTURE") && active && living && width > height && height > 0 &&
        (mode in setOf("PLAYER_CARD", "LANDSCAPE") ||
            (mode == "VERTICAL_FULLSCREEN" && playerWidth > playerHeight && playerHeight > 0))
}
