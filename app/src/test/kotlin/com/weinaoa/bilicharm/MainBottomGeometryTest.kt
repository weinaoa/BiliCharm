// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object MainBottomGeometryTest {
    @JvmStatic
    fun main(args: Array<String>) {
        check(MainBottomGeometry.collapseFrame(111, 20, 0f) == MainBottomGeometry.Frame(111, 0))
        check(MainBottomGeometry.collapseFrame(111, 21, 1f) == MainBottomGeometry.Frame(21, 21))
        check(MainBottomGeometry.collapseFrame(110, 21, 0.5f) == MainBottomGeometry.Frame(66, 11))
        check(MainBottomGeometry.collapseFrame(9, 15, 0.5f) == MainBottomGeometry.Frame(9, 5))
        check(MainBottomGeometry.collapseFrame(9, -2, 1f) == MainBottomGeometry.Frame(0, 0))
        check(MainBottomGeometry.collapseFrame(0, 12, 1f) == MainBottomGeometry.Frame(0, 0))

        val measuredHeight = 132
        for (layoutHeight in listOf(-2, -1, measuredHeight)) {
            for (extra in listOf(0, 42, 68)) {
                check(MainBottomGeometry.backgroundHeight(layoutHeight, measuredHeight, extra) == measuredHeight + extra)
            }
        }

        val unresolvedLayout = -2
        check(MainBottomGeometry.backgroundHeight(unresolvedLayout, 0, 42) == unresolvedLayout)
        check(MainBottomGeometry.backgroundHeight(150, 120, -5) == 150)
        check(MainBottomGeometry.backgroundHeight(Int.MAX_VALUE - 1, 0, 8) == Int.MAX_VALUE)

        for (occupied in listOf(-1, 0, 13, 48, 55)) {
            val expected = when {
                occupied <= 0 -> 0
                occupied < 48 -> occupied
                else -> 48
            }
            check(MainBottomGeometry.consume(occupied, 48) == expected)
        }
        for (gap in listOf(0, -20)) check(MainBottomGeometry.consume(40, gap) == 0)
    }
}
