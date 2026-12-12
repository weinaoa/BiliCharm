/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

internal object LiveGesturePolicy {
    fun blockRoomSwipe(config: Config) = config.b("LIVE_DISABLE_VERTICAL_SWIPE")

    // 8.95 uses an instance method. 9.10 passes the receiver explicitly.
    fun drawerSwipeArgument(owner: String, parameters: List<String>, isStatic: Boolean): Int? = when {
        !isStatic && parameters == listOf("boolean") -> 0
        isStatic && parameters == listOf(owner, "boolean") -> 1
        else -> null
    }

    fun blockMoreDrawer(config: Config, fromSwipe: Any?) =
        fromSwipe == true && config.b("LIVE_DISABLE_MORE_DRAWER")

    fun allowed(config: Config, width: Int, height: Int, mode: String, living: Boolean,
                active: Boolean, playerWidth: Int = 0, playerHeight: Int = 0): Boolean =
        config.b("FULLSCREEN_GESTURE") && active && living && width > height && height > 0 &&
        (mode in setOf("PLAYER_CARD", "LANDSCAPE") ||
            (mode == "VERTICAL_FULLSCREEN" && playerWidth > playerHeight && playerHeight > 0))
}
