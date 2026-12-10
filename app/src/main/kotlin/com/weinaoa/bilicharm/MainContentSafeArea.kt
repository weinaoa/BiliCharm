// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal object MainContentSafeArea {
    fun extra(viewportBottom: Int, windowBottom: Int, navigationInset: Int): Int {
        val gap = windowBottom.toLong() - viewportBottom
        val uncoveredStrip = navigationInset.coerceAtLeast(0) - gap.coerceAtLeast(0)
        val viewportOverhang = (-gap).coerceAtLeast(0)
        return (viewportOverhang + uncoveredStrip.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
