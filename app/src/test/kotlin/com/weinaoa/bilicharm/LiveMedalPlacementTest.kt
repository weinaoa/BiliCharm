/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object LiveMedalPlacementTest {
    @JvmStatic fun main(args: Array<String>) {
        val more = LiveMedalPlacement.Box(882, 3, 1080, 63)
        check(LiveMedalPlacement.beforeMore(more, 0, 219, 11) == LiveMedalPlacement.Box(652, 3, 871, 63))
        // A wider explicit-entry chip moves the medal with it, preserving their gap.
        check(LiveMedalPlacement.beforeMore(more.copy(left = 706), 0, 219, 11) ==
            LiveMedalPlacement.Box(476, 3, 695, 63))
        check(LiveMedalPlacement.beforeMore(more, 652, 219, 11) != null)
        check(LiveMedalPlacement.beforeMore(more, 653, 219, 11) == null)
        check(LiveMedalPlacement.beforeMore(more, 0, 0, 11) == null)
        check(LiveMedalPlacement.beforeMore(more, 0, 219, -1) == null)
        check(LiveMedalPlacement.beforeMore(more.copy(bottom = 3), 0, 219, 11) == null)
        check(LiveMedalPlacement.beforeMore(more, 0, Int.MAX_VALUE, 11) == null)
        println("Live medal rank-row placement tests passed: 8")
    }
}
