/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent

object LiveGesturePolicyTest {
    @JvmStatic fun main(args: Array<String>) {
        var checks = 0
        fun check(value: Boolean) {
            checks++
            kotlin.check(value)
        }
        val touches = LiveFullscreenTouches<Any>()
        val room = Any()
        val other = Any()
        for (reverse in listOf(false, true)) {
            val swipe = FullscreenSwipe()
            val start = if (reverse) 925f else 155f
            val dy = if (reverse) -40f else 40f
            val down = 123L
            check(!touches.consume(room, down, MotionEvent.ACTION_DOWN))
            swipe.down(785f, start, 2250f, 1080f, 2.75f, true, reverse, true)
            check(!swipe.move(785f, start + dy, 1, true, true).consume)
            check(swipe.move(785f, start + 2 * dy, 1, true, true).cancelNative)
            check(!touches.consume(room, down, MotionEvent.ACTION_MOVE))
            check(swipe.move(785f, start + 3 * dy, 1, true, true).target == 0)
            touches.claim(room, down)
            // The player is cancelled before the window finishes rotating. Later moves
            // can be horizontal in portrait, even after the mode transition has settled.
            check(swipe.end().consume)
            check(touches.owns(room, down))
            check(!touches.consume(other, down, MotionEvent.ACTION_MOVE))
            check(!touches.consume(room, down + 1, MotionEvent.ACTION_UP))
            repeat(32) { check(touches.consume(room, down, MotionEvent.ACTION_MOVE)) }
            check(touches.consume(room, down, MotionEvent.ACTION_POINTER_DOWN))
            check(touches.consume(room, down, MotionEvent.ACTION_POINTER_UP))
            check(touches.consume(room, down, MotionEvent.ACTION_UP))
            check(!touches.owns(room, down))
            check(!touches.consume(room, down + 1, MotionEvent.ACTION_DOWN))
            check(!touches.consume(room, down + 1, MotionEvent.ACTION_MOVE))
        }
        touches.claim(room, 200L)
        check(touches.consume(room, 200L, MotionEvent.ACTION_CANCEL))
        check(!touches.consume(room, 200L, MotionEvent.ACTION_MOVE))
        touches.claim(room, 300L)
        check(!touches.consume(room, 300L, MotionEvent.ACTION_DOWN))
        check(!touches.owns(room, 300L))

        check(LiveGesturePolicy.pinchReset("LANDSCAPE", true, true) == true)
        check(LiveGesturePolicy.pinchReset("LANDSCAPE", false, true) == false)
        check(LiveGesturePolicy.pinchReset("LANDSCAPE", true, false) == false)
        for (mode in listOf("PLAYER_CARD", "VERTICAL_FULLSCREEN", "HD_HALF_LAND", null))
            check(LiveGesturePolicy.pinchReset(mode, true, true) == null)
        for (kind in 5..6) {
            check(LiveGesturePolicy.restoreTabletLevel(kind, 854, true, "HD_HALF_LAND"))
            check(LiveGesturePolicy.restoreTabletLevel(kind, 854, true, "LANDSCAPE"))
            check(!LiveGesturePolicy.restoreTabletLevel(kind, 599, true, "LANDSCAPE"))
            check(!LiveGesturePolicy.restoreTabletLevel(kind, 854, false, "HD_HALF_LAND"))
            check(!LiveGesturePolicy.restoreTabletLevel(kind, 854, true, "VERTICAL_FULLSCREEN"))
            check(!LiveGesturePolicy.restoreTabletLevel(kind, 854, true, null))
        }
        check(LiveGesturePolicy.manualLevels(766, true, "VERTICAL_FULLSCREEN", 1915, 1077))
        check(!LiveGesturePolicy.manualLevels(766, true, "VERTICAL_FULLSCREEN", 1077, 1915))
        for (mode in listOf("VERTICAL_FULLSCREEN", "PLAYER_CARD")) {
            check(LiveGesturePolicy.manualLevels(411, true, mode, 1080, 607))
            check(LiveGesturePolicy.manualLevels(411, true, mode, 1080, 1920))
            check(!LiveGesturePolicy.manualLevels(411, false, mode, 1080, 607))
            check(!LiveGesturePolicy.manualLevels(411, true, mode, 1080, 0))
        }
        for (mode in listOf("LANDSCAPE", "HD_HALF_LAND", "UNKNOWN", null))
            check(!LiveGesturePolicy.manualLevels(411, true, mode, 1080, 607))
        check(LiveGesturePolicy.levelSide(180f, 310f, 1080, 607) == 5)
        check(LiveGesturePolicy.levelSide(900f, 310f, 1080, 607) == 6)
        check(LiveGesturePolicy.levelSide(540f, 310f, 1080, 607) == 0)
        check(LiveGesturePolicy.levelSide(180f, 900f, 1080, 607) == 0)
        check(LiveGesturePolicy.levelSide(900f, 900f, 1080, 1920) == 6)
        check(!LiveGesturePolicy.restoreTabletLevel(4, 854, true, "HD_HALF_LAND"))
        check(!LiveGesturePolicy.restoreTabletLevel(7, 854, true, "LANDSCAPE"))
        check(LiveGesturePolicy.levelSide(300f, 550f, 1915, 1077) == 5)
        check(LiveGesturePolicy.levelSide(1575f, 550f, 1915, 1077) == 6)
        check(LiveGesturePolicy.levelSide(950f, 550f, 1915, 1077) == 0)
        check(LiveGesturePolicy.levelSide(300f, 1220f, 1915, 1077) == 0)
        val off = Config()
        // The two portrait layers agree on umi. On popsicle the row keeps the landscape inset.
        check(LiveButtonLayout.paired(1200 - 1104, 1056 - 960, 144, 144, 144))
        check(LiveButtonLayout.paired(72, 72, 132, 132, 132))
        check(LiveButtonLayout.paired(0, 0, 132, 132, 132))
        check(!LiveButtonLayout.paired(0, 0, 0, 0, 0))
        check(!LiveButtonLayout.paired(-1, -1, 132, 132, 132))
        check(!LiveButtonLayout.paired(96, 0, 144, 144, 144))
        check(!LiveButtonLayout.paired(96, 96, 144, 120, 144))
        check(!LiveButtonLayout.paired(96, 96, 144, 144, 132))
        check(!LiveButtonLayout.paired(145, 145, 144, 144, 144))
        val direct = off.with("LIVE_TABLET_DIRECT_FULLSCREEN", true)
        check(!LiveGesturePolicy.directFullscreen(off, "HD_HALF_LAND", true))
        check(LiveGesturePolicy.directFullscreen(direct, "HD_HALF_LAND", true))
        check(!LiveGesturePolicy.directFullscreen(direct, "HD_HALF_LAND", false))
        check(!LiveGesturePolicy.directFullscreen(direct, "VERTICAL_FULLSCREEN", true))
        check(!LiveGesturePolicy.directFullscreen(direct, "LANDSCAPE", true))
        check(!LiveGesturePolicy.directFullscreen(direct, null, true))
        val drawer = off.with("LIVE_DISABLE_MORE_DRAWER", true)
        check(!LiveGesturePolicy.blockMoreDrawer(off, true))
        check(LiveGesturePolicy.blockMoreDrawer(drawer, true))
        check(!LiveGesturePolicy.blockMoreDrawer(drawer, false))
        check(!LiveGesturePolicy.blockMoreDrawer(drawer, null))
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("boolean"), false) == 0)
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("Owner", "boolean"), true) == 1)
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("Other", "boolean"), true) == null)
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("Owner", "boolean"), false) == null)
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("boolean"), true) == null)
        check(LiveGesturePolicy.drawerSwipeArgument("Owner", listOf("android.view.View", "android.os.Bundle"), false) == null)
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
