/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object LiveGesturePolicyTest {
    @JvmStatic fun main(args: Array<String>) {
        var checks = 0
        fun check(value: Boolean) {
            checks++
            kotlin.check(value)
        }
        val off = Config()
        val enabled = off.with("FULLSCREEN_GESTURE", true)
        for (gesture in listOf(false, true)) for (block in listOf(false, true)) {
            val config = off.with("FULLSCREEN_GESTURE", gesture).with("LIVE_DISABLE_VERTICAL_SWIPE", block)
            check(LiveGesturePolicy.blockRoomSwipe(config) == block)
            check(LiveGesturePolicy.allowed(config, 1920, 1080, "PLAYER_CARD", true, true) == gesture)
        }
        // Old backup keys cannot override the common switch or silently block room switching.
        val legacy = Config(mutableMapOf("FULLSCREEN_GESTURE" to false, "LIVE_FULLSCREEN_GESTURE" to true))
        check(!LiveGesturePolicy.allowed(legacy, 1920, 1080, "PLAYER_CARD", true, true))
        check(!LiveGesturePolicy.blockRoomSwipe(legacy))
        check("LIVE_FULLSCREEN_GESTURE" !in legacy.values)
        val common = Config(mutableMapOf("FULLSCREEN_GESTURE" to true, "LIVE_FULLSCREEN_GESTURE" to false))
        check(LiveGesturePolicy.allowed(common, 1920, 1080, "PLAYER_CARD", true, true))
        check(!LiveGesturePolicy.blockRoomSwipe(common))
        for (mode in listOf("PLAYER_CARD", "LANDSCAPE")) {
            check(LiveGesturePolicy.allowed(enabled, 1920, 1080, mode, true, true))
            check(!LiveGesturePolicy.allowed(off, 1920, 1080, mode, true, true))
            check(!LiveGesturePolicy.allowed(enabled, 1080, 1920, mode, true, true))
            check(!LiveGesturePolicy.allowed(enabled, 1080, 1080, mode, true, true))
            check(!LiveGesturePolicy.allowed(enabled, 0, 0, mode, true, true))
            check(!LiveGesturePolicy.allowed(enabled, 1920, 1080, mode, false, true))
            check(!LiveGesturePolicy.allowed(enabled, 1920, 1080, mode, true, false))
        }
        for (mode in listOf("VERTICAL_FULLSCREEN", "HD_HALF_LAND", "SMALL_WINDOW", "unknown"))
            check(!LiveGesturePolicy.allowed(enabled, 1920, 1080, mode, true, true))
        check(LiveGesturePolicy.allowed(enabled, 1920, 1080, "VERTICAL_FULLSCREEN", true, true, 1080, 607))
        check(!LiveGesturePolicy.allowed(enabled, 1080, 1920, "VERTICAL_FULLSCREEN", true, true, 1080, 2340))
        check(!LiveGesturePolicy.allowed(enabled, 1920, 1080, "VERTICAL_FULLSCREEN", true, true, 1080, 2340))
        println("Live gesture policy tests passed: $checks")
    }
}
