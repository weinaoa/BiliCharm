/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent
import kotlin.math.abs

internal enum class StoryHoldAction { PASS, MOVE, RELEASE, CANCEL }

internal fun storyHoldAction(action: Int, ownerIndex: Int, changedIndex: Int): StoryHoldAction = when {
    action == MotionEvent.ACTION_CANCEL -> StoryHoldAction.CANCEL
    ownerIndex < 0 -> StoryHoldAction.PASS
    action == MotionEvent.ACTION_MOVE -> StoryHoldAction.MOVE
    ownerIndex == changedIndex && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) ->
        StoryHoldAction.RELEASE
    else -> StoryHoldAction.PASS
}

internal fun endsPlayerPress(action: Int, ownerId: Int, changedId: Int): Boolean =
    when (action) {
        MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> true
        MotionEvent.ACTION_POINTER_UP -> changedId == ownerId
        else -> false
    }

/** A native hold must be accepted before any drag can change the base speed. */
internal class PlayerSpeedLockState {
    enum class Action { NONE, LOCK, UNLOCK }
    var lockedSpeed: Float? = null
        private set
    var holding = false
        private set
    var speed = 1f
        private set
    var action = Action.NONE
        private set
    private var x = 0f
    private var y = 0f
    private var threshold = 1f

    fun start(x: Float, y: Float, density: Float, speed: Float) {
        require(speed.isFinite() && speed > 0f)
        this.x = x; this.y = y
        threshold = 48f * density.coerceAtLeast(.5f)
        this.speed = lockedSpeed ?: speed
        holding = true
        action = Action.NONE
    }

    fun move(x: Float, y: Float) {
        if (!holding) return
        val distance = if (lockedSpeed == null) this.y - y else y - this.y
        // A horizontal drag never arms a vertical action. Returning toward the
        // starting point disarms it; hysteresis avoids flicker at the boundary.
        action = if (distance >= (if (action == Action.NONE) threshold else threshold * .65f) &&
            distance > abs(x - this.x)) {
            if (lockedSpeed == null) Action.LOCK else Action.UNLOCK
        } else Action.NONE
    }

    fun target(): Float? = if (!holding) null else when (action) {
        Action.LOCK -> speed
        Action.UNLOCK -> 1f
        Action.NONE -> null
    }

    fun finish(applied: Boolean): Action {
        val committed = if (holding && applied) action else Action.NONE
        if (committed == Action.LOCK) lockedSpeed = speed
        if (committed == Action.UNLOCK) lockedSpeed = null
        holding = false
        action = Action.NONE
        return committed
    }

    fun reset() { finish(false); lockedSpeed = null }

    fun hint(): String {
        val value = PlayerSpeedPolicy.label(speed)
        return when (action) {
            Action.LOCK -> "松手锁定 $value 倍速"
            Action.UNLOCK -> "松手取消 $value 倍速"
            Action.NONE -> if (lockedSpeed == null) "上滑锁定 $value 倍速" else "下滑取消 $value 倍速"
        }
    }
}
