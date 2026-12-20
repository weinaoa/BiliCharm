// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object VideoInsetEdgesTest {
    @JvmStatic
    fun main(args: Array<String>) {
        // The host uses a strict less-than comparison. A 56dp toolbar plus
        // a 44dp or taller status area must still pass its 100dp threshold.
        for (top in listOf(0, 33, 44, 49, 60)) {
            val trigger = videoScrimTrigger(100, top, 220)
            check(56 + top < trigger)
            check(trigger - (56 + top) == 44)
        }
        check(videoScrimTrigger(275, 90, 608) == 365)
        check(videoScrimTrigger(100, 49, 130) == 130)
        check(videoScrimTrigger(100, 49, 0) == 100)
        check(videoScrimTrigger(0, 49, 220) == 0)

        val tappable = VideoInsetEdges(11, 62, 17, 44)
        val clear = VideoInsetEdges(0, 0, 0, 0)
        val statusBars = VideoInsetEdges(0, 62, 0, 0)
        val navigationBars = VideoInsetEdges(0, 0, 0, 44)

        val settings = listOf(
            (false to false) to tappable,
            (false to true) to VideoInsetEdges(11, 62, 17, 0),
            (true to false) to VideoInsetEdges(11, 0, 17, 44),
            (true to true) to VideoInsetEdges(11, 0, 17, 0)
        )
        for ((flags, expected) in settings) {
            val (status, navigation) = flags
            val updated = tappable.without(status, navigation)
            val platform = merge(if (status) clear else statusBars, if (navigation) clear else navigationBars)
            check(updated == expected)
            check(merge(platform, updated) == expected)
        }

        val keyboard = VideoInsetEdges(0, 62, 0, 756)
        check(keyboard.without(status = true, navigation = false) == VideoInsetEdges(0, 0, 0, 756))
        check(tappable.top == 62 && tappable.bottom == 44)
    }

    private fun merge(a: VideoInsetEdges, b: VideoInsetEdges) = VideoInsetEdges(
        maxOf(a.left, b.left), maxOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)
    )
}
