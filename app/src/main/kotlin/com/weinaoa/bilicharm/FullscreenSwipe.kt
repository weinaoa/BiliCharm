/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import kotlin.math.abs

/** One exit per swipe, even if rotation itself already took the host out of fullscreen. */
internal class LandscapeExit {
    enum class Action { WAIT, BACK, DONE }
    private var finished = false

    fun advance(current: Boolean, screen: Int, portrait: Boolean, timeout: Boolean): Action {
        if (finished) return Action.DONE
        if (current && screen != 0 && !portrait && !timeout) return Action.WAIT
        finished = true
        return if (current && screen == 1) Action.BACK else Action.DONE
    }
}

/** Suppress duplicate requests only until the player reports its new mode. */
internal class FullscreenTransition(private val target: Int, private val started: Long) {
    private var pending = true

    fun blocks(screen: Int, now: Long): Boolean {
        if (screen == target || now - started >= 1600L) pending = false
        return pending
    }
}

/**
 * Kotlin port of PiliPlus _onPanUpdate/_onPanEnd's centre fullscreen branch.
 * Source: 217fb54f51f6764176319bbdedab2a7522d75401, pl_player/view/view.dart.
 * Coordinates are converted from Android pixels to Flutter-equivalent logical pixels.
 * Native touch cancellation and player eligibility belong to the Android adapters.
 */
class FullscreenSwipe {
    companion object { const val PAN_SLOP_DP = 8f }

    data class Decision(val consume: Boolean, val cancelNative: Boolean, val target: Int) {
        fun consume() = consume
        fun cancelNative() = cancelNative
        fun target() = target
    }

    private enum class Gesture { UNDECIDED, NATIVE, CENTER, CENTER_UP, CENTER_DOWN }
    private var gesture = Gesture.NATIVE
    private var startX = 0F
    private var startY = 0F
    private var panSlop = 0F
    private var nativePan = false
    private var width = 0F
    private var density = 1F
    private var initialFull = false
    private var reverse = false
    private var owned = false
    private var reason = "not-started"

    fun diagnostic() = reason

    internal fun finalConsumption(): Boolean? = when (gesture) {
        Gesture.UNDECIDED, Gesture.CENTER -> null
        else -> owned
    }

    fun down(x: Float, y: Float, width: Float, height: Float, density: Float,
             full: Boolean, reversed: Boolean, allowed: Boolean, panSlopDp: Float = PAN_SLOP_DP,
             nativePan: Boolean = false) {
        reset()
        this.nativePan = nativePan
        this.density = density.takeIf { it > 0F } ?: 1F
        panSlop = panSlopDp
        startX = x / this.density
        startY = y / this.density
        this.width = width / this.density
        initialFull = full
        reverse = reversed
        val edge = 25f * this.density
        val inside = x >= edge && x <= width - edge && y >= edge && y <= height - edge
        gesture = if (allowed && inside) Gesture.UNDECIDED else Gesture.NATIVE
        reason = if (!allowed) "player-blocked" else if (!inside) "outside-player" else "undecided"
    }

    fun move(x: Float, y: Float, pointers: Int, allowed: Boolean, full: Boolean): Decision {
        if (gesture == Gesture.NATIVE || gesture == Gesture.CENTER_UP || gesture == Gesture.CENTER_DOWN)
            return Decision(owned, false, -1)
        if (!allowed || pointers != 1 || full != initialFull) {
            reason = if (pointers != 1) "multi-touch" else "player-blocked-or-state-changed"
            gesture = Gesture.NATIVE
            return Decision(owned, false, -1)
        }
        val localX = x / density
        val dx = abs(localX - startX)
        val dy = y / density - startY
        // PiliPlus uses ScaleGestureRecognizer with DragStartBehavior.start. Its
        // local focal point is established when the pan wins the gesture arena.
        if (panSlop > 0F) {
            if (dx * dx + dy * dy > panSlop * panSlop) {
                startX = localX
                startY = y / density
                panSlop = 0F
            }
            return Decision(false, false, -1)
        }
        var cancelNative = false
        if (gesture == Gesture.UNDECIDED) {
            if (dx * dx + dy * dy < 1F) return Decision(false, false, -1)
            if (dx > 3F * abs(dy)) {
                gesture = Gesture.NATIVE
                reason = "horizontal"
            } else if (abs(dy) > 3F * dx) {
                // PiliPlus chooses the section at direction recognition, not at pointer down.
                if (localX < width / 3F || localX >= width * 2F / 3F) {
                    gesture = Gesture.NATIVE
                    reason = "side-volume-or-brightness"
                } else {
                    gesture = Gesture.CENTER
                    owned = true
                    reason = "center"
                    if (!nativePan) return Decision(true, true, -1)
                    cancelNative = true
                }
            }
            if (!cancelNative) return Decision(false, false, -1)
        }
        // Native pans measure from DOWN, including the gate's initial travel.
        val threshold = if (nativePan) PAN_SLOP_DP + 2.5F else 2.5F
        if (abs(dy) > threshold) {
            val up = dy < 0F
            gesture = if (up) Gesture.CENTER_UP else Gesture.CENTER_DOWN
            val target = up != reverse
            reason = if (target == initialFull) "wrong-direction" else if (target) "enter-request" else "exit-request"
            return Decision(true, cancelNative, if (target == initialFull) -1 else if (target) 1 else 0)
        }
        return Decision(true, cancelNative, -1)
    }

    fun cancelPointers(): Decision {
        gesture = Gesture.NATIVE
        reason = "multi-touch"
        return Decision(owned, false, -1)
    }

    fun end(): Decision {
        val consumed = owned
        reset()
        return Decision(consumed, false, -1)
    }

    fun reset() {
        gesture = Gesture.NATIVE
        owned = false
    }
}
