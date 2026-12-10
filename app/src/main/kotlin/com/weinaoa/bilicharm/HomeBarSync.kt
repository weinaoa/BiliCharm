/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**

 * Map the host's top-bar collapse distance onto the bottom bar's own height.

 */
class HomeBarSync {
    constructor() {

    }

    companion object {
        @JvmStatic fun fraction(offset: Int, scrollRange: Int): Float {
            return (if ((scrollRange <= 0)) 0F else (maxOf(0.0, minOf(1.0, (-(offset).toDouble() / scrollRange)))).toFloat())
        }

        @JvmStatic fun opacity(fraction: Float): Float {
            return (1 - maxOf(0F, minOf(1F, fraction)))
        }

        /**
         * Move the entire child window, avoiding clipping by its original surface bounds.
         */
        @JvmStatic fun floatingWindowY(fraction: Float, expandedY: Int, windowHeight: Int): Int {
            var progress: Float = maxOf(0F, minOf(1F, fraction))
            return (expandedY - Math.round((progress * maxOf(0, (expandedY + windowHeight)))))
        }

        @JvmStatic fun translation(offset: Int, scrollRange: Int, bottomHeight: Int): Float {
            if (((scrollRange <= 0) || (bottomHeight <= 0))) {
                return (0).toFloat()
            }
            return (fraction(offset, scrollRange) * bottomHeight)
        }
    }
}
