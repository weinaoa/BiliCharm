// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal object LiveNameFit {
    fun matches(short: String, full: String): Boolean {
        val prefix = when {
            short.endsWith("...") -> short.dropLast(3)
            short.endsWith('…') -> short.dropLast(1)
            else -> return false
        }
        return prefix.isNotBlank() && full != short && full.length > prefix.length &&
            full.startsWith(prefix) && full.none { it.isISOControl() }
    }

    fun width(left: Int, original: Int, right: Int, gap: Int, hidden: List<Int>): Int? {
        if (left < 0 || original <= 0 || right <= left || gap < 0) return null
        if (hidden.none { it in left until right }) return null
        return (right - left - gap).takeIf { it > original }
    }
}
