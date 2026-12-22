// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_POINTER_DOWN
import android.view.MotionEvent.ACTION_POINTER_UP
import android.view.MotionEvent.ACTION_UP

object NavigationTouchSequenceTest {
    @JvmStatic
    fun main(args: Array<String>) {
        for (w in listOf(100, 501)) {
            check(insideGlassCapsule(.1f, 50f, w, 100))
            check(insideGlassCapsule(w - .1f, 50f, w, 100))
            check(insideGlassCapsule(w / 2f, .1f, w, 100))
            check(!insideGlassCapsule(1f, 1f, w, 100))
            check(!insideGlassCapsule(w.toFloat(), 50f, w, 100))
            check(!insideGlassCapsule(-.1f, 50f, w, 100))
        }
        val input = NavigationTouchSequence()
        val otherView = NavigationTouchSequence()
        val width = 720
        val height = 160
        val strip = 40
        val edge = (height - strip).toFloat()

        check(input.onEvent(ACTION_DOWN, 5f, edge, width, height, strip, true))
        for (action in listOf(ACTION_MOVE, ACTION_POINTER_DOWN, ACTION_POINTER_UP)) {
            check(input.onEvent(action, 5f, 20f, width, height, strip, true))
            check(input.consuming)
        }
        check(!otherView.onEvent(ACTION_MOVE, 5f, edge, width, height, strip, true))
        check(input.onEvent(ACTION_UP, -1f, -1f, 0, 0, 0, false))
        check(!input.consuming)

        check(!input.onEvent(ACTION_DOWN, 5f, edge - .25f, width, height, strip, true))
        check(!input.onEvent(ACTION_MOVE, 5f, edge + 5, width, height, strip, true))
        check(!input.onEvent(ACTION_UP, 5f, edge + 5, width, height, strip, true))

        val outside = listOf(-1f to edge, width.toFloat() to edge, 5f to height.toFloat(),
            5f to Float.NaN, Float.POSITIVE_INFINITY to edge)
        for ((x, y) in outside) check(!input.onEvent(ACTION_DOWN, x, y, width, height, strip, true))
        for (inset in listOf(-20, 0)) check(!input.onEvent(ACTION_DOWN, 5f, edge, width, height, inset, true))
        check(!input.onEvent(ACTION_DOWN, 5f, edge, width, height, strip, false))
        check(!input.onEvent(ACTION_DOWN, 5f, 0f, width, 0, strip, true))

        check(input.onEvent(ACTION_DOWN, 0f, 0f, width, height, height + 20, true))
        check(!input.onEvent(ACTION_DOWN, 0f, edge - 1, width, height, strip, true))
        check(input.onEvent(ACTION_DOWN, 5f, edge, width, height, strip, true))
        check(input.onEvent(ACTION_CANCEL, 5f, edge, width, height, strip, true))
        check(!input.onEvent(ACTION_MOVE, 5f, edge, width, height, strip, true))
        check(!input.consuming)
    }
}
