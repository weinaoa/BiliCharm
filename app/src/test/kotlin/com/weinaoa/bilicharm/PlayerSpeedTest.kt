/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent

object PlayerSpeedTest {
    @JvmStatic fun main(args: Array<String>) {
        for (text in listOf("倍速播放中", "2倍速播放中", "2.5 倍速播放中", "3.0\t倍速播放中")) {
            check(PlayerSpeedPolicy.isPlaybackTip(text))
        }
        for (text in listOf(" 倍速播放中", "倍速中", "锁定倍速中", "x2 倍速播放中", "2 倍速播放中…")) {
            check(!PlayerSpeedPolicy.isPlaybackTip(text))
        }
        val native = floatArrayOf(2f, 1.5f, 1.25f, 1f, .75f, .5f)
        val extended = PlayerSpeedPolicy.menu(native)
        check(extended.contentEquals(floatArrayOf(3f, *native)))
        check(native.size == 6)
        check(PlayerSpeedPolicy.extraPosition(listOf(4f, 2f, 1f)) == 1)
        check(PlayerSpeedPolicy.extraPosition(listOf(1f, 2f, 4f)) == 2)
        val unsupported = floatArrayOf(2f, Float.NaN)
        check(PlayerSpeedPolicy.menu(unsupported) === unsupported)
        check(PlayerSpeedPolicy.extraPosition(listOf(2f, 2.9995f)) == null)
        check(PlayerSpeedPolicy.menu(extended) === extended)
        check(PlayerSpeedPolicy.menu(native.reversedArray()).last() == 3f)
        check(PlayerSpeedPolicy.tip(3f) == "3.0 倍速播放中")
        check(PlayerSpeedPolicy.tip(2.5f) == "2.5 倍速播放中")
        check(PlayerSpeedPolicy.tip(null) == null)
        check(PlayerSpeedPolicy.tip(Float.NaN) == null)
        val defaults = Config()
        check(!defaults.b("PLAYER_TRIPLE_SPEED_MENU") && !defaults.b("PLAYER_LONG_PRESS_SPEED") && !defaults.b("PLAYER_SPEED_TIP"))
        check(defaults.n("PLAYER_LONG_PRESS_SPEED_VALUE") == 300)
        for (invalid in listOf(149, 501)) check(runCatching { defaults.with("PLAYER_LONG_PRESS_SPEED_VALUE", invalid) }.isFailure)
        check(PlayerSpeedPolicy.longPressSpeed(defaults) == null)
        check(PlayerSpeedPolicy.longPressChoices(null) == listOf(null, 150, 200, 250, 300, 350, 400, 450, 500))
        val legacy = Config(mutableMapOf(
            "PLAYER_LONG_PRESS_SPEED" to true,
            "PLAYER_LONG_PRESS_SPEED_VALUE" to 325,
            "PLAYER_LONG_PRESS_SPEED_LOCK" to true,
            "PLAYER_SPEED_TIP" to true
        ))
        val legacySpeed = PlayerSpeedPolicy.longPressSpeed(legacy)
        check(legacySpeed == 325 && legacySpeed in PlayerSpeedPolicy.longPressChoices(legacySpeed))
        check(PlayerSpeedPolicy.longPressLabel(legacySpeed) == "3.25 倍")
        val draft = SettingsDraft(legacy)
        draft.replace(PlayerSpeedPolicy.withLongPressSpeed(draft.current(), null))
        val nativeSpeed = draft.current()
        check(draft.dirty() && draft.committed() == legacy)
        check(PlayerSpeedPolicy.longPressSpeed(nativeSpeed) == null && nativeSpeed.n("PLAYER_LONG_PRESS_SPEED_VALUE") == 325)
        check(nativeSpeed.b("PLAYER_LONG_PRESS_SPEED_LOCK") && nativeSpeed.b("PLAYER_SPEED_TIP"))
        val customSpeed = PlayerSpeedPolicy.withLongPressSpeed(nativeSpeed, 450)
        check(customSpeed.b("PLAYER_LONG_PRESS_SPEED") && customSpeed.n("PLAYER_LONG_PRESS_SPEED_VALUE") == 450)
        draft.discard()
        check(PlayerSpeedPolicy.longPressSpeed(draft.current()) == 325)
        check(SettingsSearch.find("三倍速").any { it.field.key == "PLAYER_TRIPLE_SPEED_MENU" })
        check(!defaults.b("PLAYER_LONG_PRESS_SPEED_LOCK"))
        val menu = "STORY_DISABLE_LONG_PRESS_MENU"
        check(!defaults.b(menu) && !legacy.b(menu))
        for (config in listOf(defaults, legacy)) {
            check(PlayerSpeedPolicy.storyMenuAction(config, true) == PlayerSpeedPolicy.StoryMenuAction.NATIVE)
            check(PlayerSpeedPolicy.storyMenuAction(config.with(menu, true), false) == PlayerSpeedPolicy.StoryMenuAction.BLOCK)
        }
        check(PlayerSpeedPolicy.storyMenuAction(defaults.with(menu, true), true) == PlayerSpeedPolicy.StoryMenuAction.BLOCK)
        check(PlayerSpeedPolicy.storyMenuAction(legacy.with(menu, true), true) == PlayerSpeedPolicy.StoryMenuAction.SPEED)
        check(SettingsSearch.find("Story 长按菜单").first().field.key == menu)
        check(SettingsSearch.find("上半屏").any { it.field.key == menu && it.page == "视频播放" })
        check(SettingsSearch.find("锁定倍速").any { it.field.key == "PLAYER_LONG_PRESS_SPEED_LOCK" })
        val lock = PlayerSpeedLockState()
        for (index in 0..1) {
            check(storyHoldAction(MotionEvent.ACTION_POINTER_DOWN, index, 1 - index) == StoryHoldAction.PASS)
            check(storyHoldAction(MotionEvent.ACTION_MOVE, index, 0) == StoryHoldAction.MOVE)
            check(storyHoldAction(MotionEvent.ACTION_POINTER_UP, index, 1 - index) == StoryHoldAction.PASS)
            check(storyHoldAction(MotionEvent.ACTION_POINTER_UP, index, index) == StoryHoldAction.RELEASE)
        }
        check(storyHoldAction(MotionEvent.ACTION_UP, 0, 0) == StoryHoldAction.RELEASE)
        check(storyHoldAction(MotionEvent.ACTION_MOVE, -1, 0) == StoryHoldAction.PASS)
        check(storyHoldAction(MotionEvent.ACTION_CANCEL, -1, 0) == StoryHoldAction.CANCEL)
        // Pointer IDs need not start at zero or match the current index.
        for (owner in listOf(0, 7)) {
            val other = 1
            check(!endsPlayerPress(MotionEvent.ACTION_POINTER_DOWN, owner, other))
            check(!endsPlayerPress(MotionEvent.ACTION_MOVE, owner, owner))
            check(!endsPlayerPress(MotionEvent.ACTION_POINTER_UP, owner, other))
            check(endsPlayerPress(MotionEvent.ACTION_POINTER_UP, owner, owner))
            check(endsPlayerPress(MotionEvent.ACTION_UP, owner, owner))
            check(endsPlayerPress(MotionEvent.ACTION_CANCEL, owner, other))
        }
        lock.move(100f, 0f)
        check(lock.target() == null) // movement without an accepted native hold
        lock.start(100f, 200f, 2f, 2.5f)
        check(lock.hint() == "上滑锁定 2.5 倍速")
        lock.move(100f, 900f)
        check(lock.target() == null) // Reaching the Story bottom edge cannot lock an unlocked hold.
        lock.move(100f, 105f)
        check(lock.target() == null)
        lock.move(100f, 100f)
        check(lock.hint() == "松手锁定 2.5 倍速" && lock.target() == 2.5f)
        lock.move(100f, 170f)
        check(lock.target() == null) // reverse drag revokes the action
        lock.move(250f, 100f)
        check(lock.target() == null) // horizontal motion is not a lock
        lock.move(100f, 100f)
        check(lock.finish(false) == PlayerSpeedLockState.Action.NONE && lock.lockedSpeed == null)
        lock.start(100f, 200f, 2f, 2.5f)
        lock.move(100f, 90f)
        check(lock.finish(true) == PlayerSpeedLockState.Action.LOCK && lock.lockedSpeed == 2.5f)
        lock.start(100f, 200f, 2f, 3f)
        check(lock.speed == 2.5f && lock.hint() == "下滑取消 2.5 倍速")
        check(lock.finish(false) == PlayerSpeedLockState.Action.NONE && lock.lockedSpeed == 2.5f)
        lock.start(100f, 200f, 2f, 3f)
        lock.move(100f, 300f)
        check(lock.hint() == "松手取消 2.5 倍速" && lock.target() == 1f)
        check(lock.finish(true) == PlayerSpeedLockState.Action.UNLOCK && lock.lockedSpeed == null)
        lock.start(0f, 100f, 1f, 5f)
        lock.move(0f, 0f); lock.finish(true); lock.reset()
        check(!lock.holding && lock.lockedSpeed == null && lock.target() == null)
        println("PlayerSpeedTest: native menu ordering, idempotence, actual-speed labels, opt-in defaults and validation passed")
        println("PlayerSpeedLock: accepted holds, density thresholds, reverse/horizontal/cancel, lock, unlock and reset passed")
    }
}
