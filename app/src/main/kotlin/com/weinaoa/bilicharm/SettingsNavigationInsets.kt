// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup

/** Extend the preferences list while keeping its final row out of the system gesture area. */
internal class SettingsNavigationInsets(private val activity: Activity) {
    private var list: ListInsets? = null

    fun bind(content: View): Boolean {
        if (activity.javaClass.name != "com.bilibili.app.preferences.BiliPreferencesActivity") return false
        val recyclerId = activity.resources.externalIdentifier("recycler_view", "id", activity.packageName)
        if (recyclerId == 0) return false
        val recycler = content.findViewById<View>(recyclerId) as? ViewGroup ?: return false
        if (list?.view !== recycler) {
            restore()
            list = ListInsets(recycler)
        }
        return true
    }

    fun apply(inset: Int): Boolean = list?.extend(inset) == true

    fun restore() {
        val previous = list
        list = null
        previous?.release()
    }

    private class ListInsets(val view: ViewGroup) {
        private val padding = BottomSheetInsetState()
        private val touchInset = NavigationTouchSafety.Reservation()
        private val originalClip = view.clipToPadding

        fun extend(inset: Int): Boolean {
            val wantedPadding = padding.apply(view.paddingBottom, inset)
            val changedPadding = setBottomPadding(wantedPadding)
            val wasClipped = view.clipToPadding
            if (wasClipped) view.clipToPadding = false
            touchInset.place(view, inset)
            return changedPadding || wasClipped
        }

        fun release() {
            touchInset.release()
            if (!padding.captured) return
            setBottomPadding(padding.restore(view.paddingBottom))
            if (!view.clipToPadding) view.clipToPadding = originalClip
        }

        private fun setBottomPadding(bottom: Int): Boolean {
            if (view.paddingBottom == bottom) return false
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bottom)
            return true
        }
    }
}
