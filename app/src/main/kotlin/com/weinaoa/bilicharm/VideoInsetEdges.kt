// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

// Material compares the visible app bar height (including our toolbar offset)
// against the host threshold. Keep the original reveal distance below the toolbar.
internal fun videoScrimTrigger(native: Int, extraTop: Int, expanded: Int): Int {
    if (native <= 0 || extraTop <= 0 || native >= expanded) return native
    return native + minOf(extraTop, expanded - native)
}

internal data class VideoInsetEdges(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun without(status: Boolean, navigation: Boolean): VideoInsetEdges =
        copy(top = top.takeUnless { status } ?: 0, bottom = bottom.takeUnless { navigation } ?: 0)
}
