// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object MainContentSafeAreaTest {
    @JvmStatic
    fun main(args: Array<String>) {
        val window = 2010
        for (nav in listOf(-6, 0, 7, 31, 60, 103)) {
            val firstCoveredRow = window - nav.coerceAtLeast(0)
            for (viewport in 1890..2050 step 8) {
                val coveredRows = (firstCoveredRow until viewport).count()
                check(MainContentSafeArea.extra(viewport, window, nav) == coveredRows)
            }
        }

        val nativePadding = 63
        val list = DetailInsetState()
        for ((viewport, expectedPadding) in listOf(2010 to 101, 2000 to 91, 1930 to nativePadding)) {
            val added = MainContentSafeArea.extra(viewport, window, 38)
            list.apply(nativePadding, -1, viewport, added, fixed = false)
            check(list.lastHeight == -1 && list.lastPadding == expectedPadding)
            list.restored()
        }

        check(MainContentSafeArea.extra(Int.MAX_VALUE, Int.MIN_VALUE, 8) == Int.MAX_VALUE)
    }
}
