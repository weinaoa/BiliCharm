/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Let the native speed manager own a hold; only apply Android's movement slop to our pan. */
internal class NativePressGate(x: Float, y: Float, slop: Int) {
    private val startX = x
    private val startY = y
    private val slopSquared = slop.toFloat() * slop
    private var mode = 0 // pending, pan, native

    fun move(x: Float, y: Float): Boolean {
        if(mode != 0) return mode == 1
        val dx = x-startX; val dy = y-startY
        if(dx*dx+dy*dy > slopSquared) mode = 1
        return mode == 1
    }

    fun acceptRelease(x: Float, y: Float, elapsed: Long, longPressTimeout: Int): Boolean =
        elapsed >= 0 && elapsed < longPressTimeout && move(x, y)

    fun nativePress() { if(mode == 0) mode = 2 }
}
