/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Freeze native dock binding while the editor retains focus after hiding the IME. */
internal class DetailDockVisibility {
    private var waitingForEditorReturn = false

    fun update(imeVisible: Boolean, pageFocused: Boolean): Boolean {
        if (imeVisible) {
            waitingForEditorReturn = true
            return false
        }
        if (waitingForEditorReturn && !pageFocused) return false
        waitingForEditorReturn = false
        return true
    }

    fun reset() { waitingForEditorReturn = false }
}
