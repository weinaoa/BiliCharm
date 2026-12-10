/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.view.isVisible
import androidx.core.view.children
import androidx.core.view.updatePadding

class PageNavigationInsets {
    private class Page(val controls: ViewGroup, parent: ViewGroup, window: Window?) {
        private val originalClip = controls.clipToPadding
        private val bottom = BottomSheetInsetState()
        val surface = NavigationInsetSurface(parent, controls, window)

        fun extend(inset: Int): Boolean {
            val native = controls.paddingBottom
            val required = bottom.apply(native, inset)
            val wasClipped = controls.clipToPadding
            if (required != native) controls.updatePadding(bottom = required)
            if (wasClipped) controls.clipToPadding = false
            surface.apply(inset)
            return required != native || wasClipped
        }

        fun release() {
            surface.restore()
            val native = bottom.restore(controls.paddingBottom)
            if (native != controls.paddingBottom) controls.updatePadding(bottom = native)
            if (!controls.clipToPadding) controls.clipToPadding = originalClip
        }
    }

    private var current: Page? = null

    fun apply(content: View, inset: Int, webWindow: Window? = null): Boolean {
        val parent = content as? ViewGroup
        val controls = parent?.children?.filterIsInstance<ViewGroup>()?.firstOrNull { it.isVisible }
        if (controls !== current?.controls) {
            restore()
            if (controls != null) current = Page(controls, parent, webWindow)
        }
        return current?.extend(inset) ?: false
    }

    fun surfaceColor(): Int? = current?.surface?.surfaceColor()

    fun restore() {
        current?.release()
        current = null
    }
}
