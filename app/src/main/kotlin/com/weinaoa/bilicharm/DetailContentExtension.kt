/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup

/** Use the same list constraints and ownership checks for native and floating controls. */
class DetailContentExtension(activity: Activity, bar: ViewGroup, decor: View,
                             private val surface: View, private val overlay: FloatingDockOverlay) {
    private val viewport = DetailScrollViewport(activity, bar, decor)
    // Compose-based Opus controls can be nested separately from the scrolling list.
    private val dynamic = bar.id == activity.resources.externalIdentifier("opus_bottom_layout", "id", activity.packageName) ||
        bar.id == activity.resources.externalIdentifier("lay_action", "id", activity.packageName)

    @androidx.annotation.RequiresApi(33)
    fun apply() {
        if(!surface.isLaidOut || surface.height<=0) return
        val at = IntArray(2)
        surface.getLocationOnScreen(at)
        viewport.apply(at[1] - Math.round(overlay.translation()), dynamic)
    }

    fun restore() = viewport.restore()
}
