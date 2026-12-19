/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import androidx.core.view.updatePadding

internal class BottomSheetNavigationInsets(private val sheet: ViewGroup, private val story: Boolean) {
    private fun storyId(name: String) = if (story) {
        sheet.resources.externalIdentifier(name, "id", sheet.context.packageName)
    } else 0

    private val spaceId = storyId("space_content")
    private val headerId = storyId("space_dialog_goto")
    private val listId = storyId("space_list")
    private var grid: PagerNavigationInsets.ListInset? = null
    private val touch = NavigationTouchSafety.Reservation()

    // The avatar preview is a native grid, separate from the full author space.
    private fun spaceGrid(): ViewGroup? {
        if (spaceId <= 0 || headerId <= 0 || listId <= 0) return null
        val space = sheet.findViewById<View>(spaceId) ?: return null
        if (space.findViewById<View>(headerId) == null) return null
        val list = space.findViewById<View>(listId) as? ViewGroup ?: return null
        return list.takeIf { it.isShown && it.isLaidOut && it.height > 0 &&
            (it is android.widget.GridView || it.isNestedScrollingEnabled ||
                it.javaClass.name == "androidx.recyclerview.widget.RecyclerView") }
    }

    private val nativeClipping = sheet.clipToPadding
    private val bottom = BottomSheetInsetState()
    private val backdrop = NavigationInsetSurface(sheet)

    fun apply(inset: Int): Boolean {
        val list = spaceGrid()
        if (grid?.view !== list) {
            grid?.restore()
            grid = list?.let { PagerNavigationInsets.ListInset(it) }
        }
        val changed = grid?.apply(inset) == true
        if (spaceId > 0) touch.place(list, inset)
        val current = sheet.paddingBottom
        // Sample the host surface before extending its padding on the first pass.
        backdrop.apply(current)
        val required = bottom.apply(current, if (list == null) inset else 0)
        val wasClipped = sheet.clipToPadding
        if (current != required) sheet.updatePadding(bottom = required)
        if (wasClipped) sheet.clipToPadding = false
        if (required != current) backdrop.apply(required)
        return changed || wasClipped || required != current
    }

    fun surfaceColor() = backdrop.surfaceColor()

    fun restore() {
        grid?.restore()
        grid = null
        touch.release()
        backdrop.restore()
        val native = bottom.restore(sheet.paddingBottom)
        if (native != sheet.paddingBottom) sheet.updatePadding(bottom = native)
        sheet.clipToPadding = nativeClipping
    }
}
