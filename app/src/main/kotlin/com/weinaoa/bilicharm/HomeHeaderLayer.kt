/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** A hidden skin is normal on an unthemed home page. Never replace a visible
 * image during a layout pass or draw through an ambiguous host hierarchy. */
internal enum class HomeHeaderLayer {
    PLAIN, ARTWORK, WAIT, UNSUPPORTED;

    companion object {
        fun resolve(
            matches: Int, visible: Boolean, width: Int, height: Int,
            imageWidth: Int, imageHeight: Int
        ): HomeHeaderLayer = when {
            matches !in 0..1 -> UNSUPPORTED
            width <= 0 || height <= 0 -> WAIT
            matches == 0 || !visible -> PLAIN
            imageWidth <= 0 || imageHeight <= 0 -> WAIT
            imageWidth != width -> UNSUPPORTED
            else -> ARTWORK
        }
    }
}
