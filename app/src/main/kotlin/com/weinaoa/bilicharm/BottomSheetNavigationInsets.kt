/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.ViewGroup
import androidx.core.view.updatePadding

internal class BottomSheetNavigationInsets(private val sheet: ViewGroup) {
    private val nativeClipping = sheet.clipToPadding
    private val bottom = BottomSheetInsetState()
    private val backdrop = NavigationInsetSurface(sheet)

    fun apply(inset: Int): Boolean {
        val current = sheet.paddingBottom
        // Sample the host surface before extending its padding on the first pass.
        backdrop.apply(current)
        val required = bottom.apply(current, inset)
        val wasClipped = sheet.clipToPadding
        if (current != required) sheet.updatePadding(bottom = required)
        if (wasClipped) sheet.clipToPadding = false
        if (required != current) backdrop.apply(required)
        return wasClipped || required != current
    }

    fun surfaceColor() = backdrop.surfaceColor()

    fun restore() {
        backdrop.restore()
        val native = bottom.restore(sheet.paddingBottom)
        if (native != sheet.paddingBottom) sheet.updatePadding(bottom = native)
        sheet.clipToPadding = nativeClipping
    }
}
