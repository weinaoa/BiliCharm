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

/** Slide out only when the sheet header reaches the dock, including reverse drags. */
internal fun storyDockOffset(pagerTop: Int, windowHeight: Int, dockHeight: Int): Float =
    (pagerTop - (windowHeight - dockHeight)).coerceIn(0, dockHeight).toFloat()

/** Bound a missing-input transition so an unsupported page falls back to native controls. */
internal class CommentDockTransition {
    private var since: Long? = null
    val waiting get() = since != null

    fun hold(now: Long, ready: Boolean, hasPage: Boolean): Boolean {
        if (ready || !hasPage) {
            reset()
            return false
        }
        val start = since ?: now.also { since = it }
        return now - start < 300
    }

    fun reset() { since = null }
}
