// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import com.weinaoa.bilicharm.PlayerTipGeometry.Bounds
import com.weinaoa.bilicharm.PlayerTipGeometry.Position

object PlayerTipGeometryTest {
    @JvmStatic
    fun main(args: Array<String>) {
        check(remainingTopInset(90, 0) == 90)
        check(remainingTopInset(90, 40) == 50)
        check(remainingTopInset(90, 120) == 0)
        check(remainingTopInset(0, -20) == 0)
        val screen = Bounds(0, 0, 720, 1600)
        val inline = Bounds(0, 0, 720, 405)
        val statusBottom = 64
        val fit = Bounds(0, statusBottom, 720, 469)
        val corner = Bounds(15, 0, 85, statusBottom)
        val notch = Bounds(280, 0, 440, statusBottom)
        val gap = 12

        for (player in listOf(inline, fit, screen)) {
            val native = PlayerTipGeometry.place(player, screen, statusBottom, listOf(corner), 300, 56, gap)
            val lock = PlayerTipGeometry.place(player, screen, statusBottom, listOf(corner), 240, 44, gap)
            check(native == Position(210, statusBottom + gap))
            check(lock == Position(240, statusBottom + gap))
        }

        val unobstructed = PlayerTipGeometry.place(screen, screen, 0, listOf(corner), 300, 56, gap)
        val obstructed = PlayerTipGeometry.place(screen, screen, 0, listOf(notch), 300, 56, gap)
        val covered = PlayerTipGeometry.place(screen, screen, statusBottom, listOf(notch), 300, 56, gap)
        check(unobstructed == Position(210, gap))
        check(obstructed == Position(210, statusBottom + gap))
        check(covered == obstructed)

        val rotated = Bounds(0, 0, 1600, 720)
        val leftCutout = Bounds(0, 250, 55, 470)
        check(PlayerTipGeometry.place(rotated, rotated, 0, listOf(leftCutout), 300, 56, gap) == Position(650, gap))

        val first = Bounds(280, 10, 410, 50)
        val second = Bounds(300, 75, 415, 95)
        val belowTip = Bounds(300, 200, 415, 250)
        check(PlayerTipGeometry.place(screen, screen, 0, listOf(belowTip, second, first),
            300, 56, gap) == Position(210, 107))
        check(PlayerTipGeometry.place(screen, screen, 0, listOf(first.copy(top = gap + 56, bottom = 90)),
            300, 56, gap) == Position(210, gap))

        val offsetWindow = Bounds(80, 120, 800, 1500)
        check(PlayerTipGeometry.place(offsetWindow, offsetWindow, 184, emptyList(), 300, 56, gap) == Position(290, 196))
        check(PlayerTipGeometry.place(inline, screen, 0, emptyList(), 721, 50, gap) == null)
        val shortPlayer = Bounds(0, 0, 720, 115)
        check(PlayerTipGeometry.place(shortPlayer, screen, statusBottom, emptyList(), 300, 50, gap) == null)
    }
}
