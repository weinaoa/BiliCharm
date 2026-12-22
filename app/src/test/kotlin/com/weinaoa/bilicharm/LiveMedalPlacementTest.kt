/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object LiveMedalPlacementTest {
    @JvmStatic fun main(args: Array<String>) {
        val more = LiveMedalPlacement.Box(882, 3, 1080, 63)
        check(LiveMedalPlacement.place(more, 0, 219, 11) == LiveMedalPlacement.Box(652, 3, 871, 63))
        // A wider explicit-entry chip moves the medal with it, preserving their gap.
        check(LiveMedalPlacement.place(more.copy(left = 706), 0, 219, 11) ==
            LiveMedalPlacement.Box(476, 3, 695, 63))
        check(LiveMedalPlacement.place(more, 652, 219, 11) != null)
        check(LiveMedalPlacement.place(more, 653, 219, 11) == null)
        check(LiveMedalPlacement.place(more, 0, 0, 11) == null)
        check(LiveMedalPlacement.place(more, 0, 219, -1) == null)
        check(LiveMedalPlacement.place(more.copy(bottom = 3), 0, 219, 11) == null)
        check(LiveMedalPlacement.place(more, 0, Int.MAX_VALUE, 11) == null)
        val end = LiveMedalPlacement.Box(850, 3, 1069, 63)
        check(LiveMedalPlacement.place(more, 0, 219, 11, moreHidden = true) == end)
        check(LiveMedalPlacement.place(more.copy(left = 706), 0, 219, 11, moreHidden = true) == end)
        check(LiveMedalPlacement.place(more.copy(left = 1962, right = 2160), 0, 219, 11, true) ==
            LiveMedalPlacement.Box(1930, 3, 2149, 63))
        check(LiveMedalPlacement.place(more, 0, 219, 11, true, 950) == LiveMedalPlacement.Box(720, 3, 939, 63))
        check(LiveMedalPlacement.place(more, 0, 219, 11, false, 950) == LiveMedalPlacement.Box(652, 3, 871, 63))
        check(LiveMedalPlacement.place(more, 0, 219, 11, true, 229) == null)
        println("Live medal rank-row placement tests passed: 14")
    }
}
