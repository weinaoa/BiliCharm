/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object NavigationTransitionTest {
    @JvmStatic fun main(args: Array<String>) {
        val windows = List(2) { NavigationVisibility() }
        val transitions = listOf(0 to true, 1 to true, 0 to false, 0 to true,
            1 to false, 0 to false, 0 to true, 0 to true)
        val expected = listOf(1, 3, 2, 3, 1, 0, 1, 1)
        fun visibleWindows(edge: Boolean, floating: Boolean) = windows.indices.sumOf { index: Int ->
            if (windows[index].needsNavigationInsets(edge, floating)) 1 shl index else 0
        }
        check(visibleWindows(true, true) == 0)
        transitions.forEachIndexed { frame, (index, show) ->
            windows[index].started = show
            check(visibleWindows(true, false) == expected[frame])
            check(visibleWindows(false, true) == expected[frame])
            check(visibleWindows(false, false) == 0)
        }
    }
}
