/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent
import java.util.WeakHashMap

/** Window ownership outlives the player view and the layout transition, never a new DOWN. */
internal class LiveFullscreenTouches<Host : Any> {
    private val claimed = WeakHashMap<Host, Long>()

    fun claim(host: Host, downTime: Long) {
        claimed[host] = downTime
    }

    fun owns(host: Host, downTime: Long) = claimed[host] == downTime

    fun consume(host: Host, downTime: Long, action: Int): Boolean {
        if (action == MotionEvent.ACTION_DOWN) {
            claimed.remove(host)
            return false
        }
        if (!owns(host, downTime)) return false
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) claimed.remove(host)
        return true
    }
}

internal object LiveGesturePolicy {
    fun pinchReset(mode: String?, controlsShown: Boolean, resized: Boolean): Boolean? =
        if (mode == "LANDSCAPE") controlsShown && resized else null

    fun directFullscreen(config: Config, requested: String?, entering: Boolean) =
        entering && requested == "HD_HALF_LAND" && config.b("LIVE_TABLET_DIRECT_FULLSCREEN")

    // Native live scroll codes: 5 = brightness, 6 = media volume.
    fun restoreTabletLevel(kind: Int, smallestWidthDp: Int, landscape: Boolean, mode: String?) =
        kind in 5..6 && smallestWidthDp >= 600 && landscape &&
            (mode == "HD_HALF_LAND" || mode == "LANDSCAPE")

    // Screen orientation and the measured video viewport can differ in a portrait room.
    fun manualLevels(smallestWidthDp: Int, portrait: Boolean, mode: String?, width: Int, height: Int) =
        width > 0 && height > 0 && when {
            smallestWidthDp >= 600 -> mode == "VERTICAL_FULLSCREEN" && width > height
            else -> portrait && (mode == "VERTICAL_FULLSCREEN" || mode == "PLAYER_CARD")
        }

    fun levelSide(x: Float, y: Float, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || y !in height * .1f..height * .95f) return 0
        return when {
            x >= width * .01f && x < width / 3f -> 5
            x > width * 2f / 3f && x <= width * .95f -> 6
            else -> 0
        }
    }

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
