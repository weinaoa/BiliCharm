/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object NativePressGateTest {
    @JvmStatic fun main(args: Array<String>) {
        val hold = NativePressGate(100f,100f,24)
        check(!hold.move(105f,104f))
        hold.nativePress()
        check(!hold.move(100f,120f))
        check(!hold.move(100f,200f)) // our pan cannot take over an actual native speed hold
        val pan = NativePressGate(0f,0f,24)
        check(!pan.move(0f,24f))
        check(pan.move(0f,25f))
        check(pan.move(0f,40f)) // already-owned swipe remains a swipe
        val earlyNative = NativePressGate(0f,0f,24)
        earlyNative.nativePress()
        check(!earlyNative.move(0f,30f))
        println("NativePressGate: sub-slop jitter, prolonged hold, native speed ownership and real swipe arbitration passed")
    }
}
