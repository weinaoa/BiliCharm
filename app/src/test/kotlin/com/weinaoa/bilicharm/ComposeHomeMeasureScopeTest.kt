// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object ComposeHomeMeasureScopeTest {
    @JvmStatic
    fun main(args: Array<String>) {
        for (inset in listOf(-2f, 0f, 11f)) {
            val grant = inset.coerceAtLeast(0f)
            val container = ComposeHomeMeasureScope.Container(inset, .4f)
            container.reachedRowBoundary()
            check(container.claimSpacer() == null)
            check(container.consumeCollapse() == .4f)
            check(container.size(60f) == 60f + grant && container.size(18f) == 18f)
            check(container.consumeCollapse() == null)

            for (skin in listOf(null, 52f, 51.995f, 52.005f)) {
                val row = ComposeHomeMeasureScope.Row(inset)
                check(row.claimSpacer() == null && row.consumeCollapse() == null)
                for (unrelated in listOf(24f, 51.99f, 52.01f)) check(row.size(unrelated) == unrelated)
                check(row.size(Float.NaN).isNaN())
                skin?.let { check(row.size(it) == it + grant && row.size(it) == it) }
                repeat(2) { row.reachedRowBoundary() }
                check(row.size(52f) == 52f)
                check(row.claimSpacer() == inset.takeIf { it > 0f })
                row.reachedRowBoundary()
                check(row.claimSpacer() == null)
            }
        }
    }
}
