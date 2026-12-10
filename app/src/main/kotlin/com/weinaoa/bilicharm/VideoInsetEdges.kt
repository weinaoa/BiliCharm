// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal data class VideoInsetEdges(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun without(status: Boolean, navigation: Boolean): VideoInsetEdges =
        copy(top = top.takeUnless { status } ?: 0, bottom = bottom.takeUnless { navigation } ?: 0)
}
