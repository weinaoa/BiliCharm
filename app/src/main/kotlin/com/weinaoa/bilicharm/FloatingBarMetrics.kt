/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * One visual height for the home dock and both native detail toolbars.
 */
class FloatingBarMetrics {
    constructor() {

    }

    companion object {
        @JvmField val HEIGHT_DP: Int = 54

        @JvmField val BOTTOM_GAP_DP: Int = 4

        @JvmField val SIDE_GAP_DP: Int = 16

        /** My already reserves its native dock: only fill missing floating coverage. */
        @JvmStatic fun finiteEndPadding(original: Int, required: Int): Int =
            maxOf(original, required)

        @JvmStatic fun bottomMargin(systemInset: Int, parentReserved: Int, original: Int, gap: Int): Int {
            return maxOf(original, ((systemInset + gap) - parentReserved))
        }
    }
}
