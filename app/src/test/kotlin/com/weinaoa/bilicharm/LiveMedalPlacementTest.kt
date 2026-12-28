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
        val full = LiveMedalPlacement.slots(more, 460, 1080, 11, false, 219, 99)
        check(full.medal == LiveMedalPlacement.Box(652, 3, 871, 63))
        check(full.sc == LiveMedalPlacement.Box(542, 3, 641, 63))
        val hidden = LiveMedalPlacement.slots(more, 0, 1080, 11, true, 219, 99)
        check(hidden.medal == end && hidden.sc?.right == 839)
        check(LiveMedalPlacement.slots(more, 0, 950, 11, true, 0, 99).sc?.right == 939)
        check(LiveMedalPlacement.slots(more, 543, 1080, 11, false, 219, 99).sc == null)
        check(LiveMedalPlacement.slots(more, 660, 1080, 11, false, 219, 99).sc?.right == 871)
        // The row begins at y=222 on screen inside a header starting below a 90px inset.
        check(full.sc?.offset(0, 222 - 90) == LiveMedalPlacement.Box(542, 135, 641, 195))
        check(full.medal?.offset(90, 192) == LiveMedalPlacement.Box(742, 195, 961, 255))
        val ranks = listOf(33 until 176, 187 until 330)
        fun shift(hot: Boolean, popular: Boolean) = LiveMedalPlacement.rankShifts(ranks, listOf(hot, popular), 341)
        check(shift(false, false) == null)
        check(shift(true, true) == LiveMedalPlacement.RankShifts(0, -308))
        check(shift(true, false) == LiveMedalPlacement.RankShifts(-154, -154))
        check(shift(false, true) == LiveMedalPlacement.RankShifts(0, -154))
        check(LiveMedalPlacement.rankShifts(listOf(33..175, 187..447), listOf(false, true), 459) ==
            LiveMedalPlacement.RankShifts(0, -272))
        check(LiveMedalPlacement.rankShifts(listOf(33..175), listOf(true), 187)?.camera == -154)
        check(LiveMedalPlacement.rankShifts(ranks, listOf(true, true), 260) == null)
        check(LiveMedalPlacement.rankShifts(emptyList(), emptyList(), 33) == null)
        println("Live rank-row placement tests passed: 30")
    }
}
