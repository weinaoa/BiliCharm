/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



class FloatingBarMetricsTest {
    companion object {
        @JvmStatic fun main(args: Array<String>) {
            check((FloatingBarMetrics.HEIGHT_DP == 54), "shared home/comment/dynamic height")
            check((FloatingBarMetrics.BOTTOM_GAP_DP == 4), "shared upstream vertical position")
            check((FloatingBarMetrics.SIDE_GAP_DP == 16), "shared home/comment/dynamic side margin")
            check((FloatingBarMetrics.bottomMargin(60, 0, 0, 36) == 96), "edge-to-edge parent needs safe inset and home gap")
            check((FloatingBarMetrics.bottomMargin(60, 60, 0, 36) == 36), "parent already reserved navigation inset")
            check((FloatingBarMetrics.bottomMargin(60, 96, 0, 36) == 0), "parent already reserved both")
            check((FloatingBarMetrics.bottomMargin(60, 0, 20, 36) == 96), "native margin is not added twice")
            check((FloatingBarMetrics.bottomMargin(0, 0, 0, 36) == 36), "no system strip still keeps home gap")
            check((FloatingBarMetrics.bottomMargin(60, 120, 8, 36) == 8), "never reduce original native margin")
            check(FloatingBarMetrics.finiteEndPadding(173, 253) == 253, "finite My uses total coverage once")
            check(FloatingBarMetrics.finiteEndPadding(300, 253) == 300, "preserve larger host safety")
            check(FloatingBarMetrics.finiteEndPadding(173, 0) == 173, "no overlay keeps host padding")
            check(FloatingBarMetrics.finiteEndPadding(253, 253) == 253, "reapplication stays stable")
            System.out.println("Floating bar geometry: 13 checks passed")
        }

        @JvmStatic fun check(value: Boolean, name: String) {
            if (!value) {
                throw AssertionError(name)
            }
        }
    }
}
