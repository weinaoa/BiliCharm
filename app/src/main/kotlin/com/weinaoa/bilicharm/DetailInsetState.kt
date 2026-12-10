// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** Keeps the host's dimensions even when it reuses layout values written by the module. */
internal class DetailInsetState {
    private class Dimension {
        var native = 0
            private set
        var written: Int? = null

        fun observe(actual: Int) {
            if (actual != written) native = actual
        }
    }

    private val bottom = Dimension()
    private val layoutHeight = Dimension()
    private var naturalHeight = 0
    var applied = false
        private set

    val padding get() = bottom.native
    val height get() = layoutHeight.native
    val lastPadding get() = bottom.written ?: 0
    val lastHeight get() = layoutHeight.written ?: 0

    fun apply(currentPadding: Int, currentHeight: Int, currentMeasuredHeight: Int, inset: Int, fixed: Boolean) {
        if (!applied && currentMeasuredHeight != layoutHeight.written) naturalHeight = currentMeasuredHeight
        bottom.observe(currentPadding)
        layoutHeight.observe(currentHeight)
        bottom.written = extend(padding, inset)
        layoutHeight.written = if (!fixed) height else extend(height.takeIf { it > 0 } ?: naturalHeight, inset)
        applied = true
    }

    fun restored() {
        applied = false
    }

    private fun extend(size: Int, inset: Int): Int =
        (size.toLong() + inset.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
