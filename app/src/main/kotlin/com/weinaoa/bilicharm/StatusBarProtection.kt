/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.insets.GradientProtection
import androidx.core.view.insets.ColorProtection
import androidx.core.view.insets.Protection
import androidx.core.view.insets.ProtectionLayout

/** AndroidX owns gradient rendering, thickness and system-bar visibility handling. */
internal class StatusBarProtection(private val window: Window) {
    private data class Edges(val top: Boolean, val bottom: Int?)
    private data class Overlay(val view: ProtectionLayout, val edges: Edges, val gradient: GradientProtection?)

    private var overlay: Overlay? = null

    fun apply(statusGradient: Boolean = true, navigationColor: Int? = null) {
        val parent = window.decorView as? ViewGroup ?: return
        val edges = Edges(statusGradient, navigationColor)
        val topColor = when {
            !statusGradient -> null
            WindowCompat.getInsetsController(window, parent).isAppearanceLightStatusBars -> Color.WHITE
            else -> Color.BLACK
        }
        val current = overlay
        if (current?.edges == edges && current.view.parent === parent) {
            if (topColor != null) current.gradient?.color = topColor
            return
        }

        restore()
        if (topColor == null && navigationColor == null) return
        val gradient = topColor?.let { GradientProtection(WindowInsetsCompat.Side.TOP, it) }
        val bottom = navigationColor?.let { ColorProtection(WindowInsetsCompat.Side.BOTTOM, it) }
        val layer = ProtectionLayout(parent.context, listOfNotNull<Protection>(gradient, bottom))
        layer.isClickable = false
        layer.isFocusable = false
        layer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        parent.addView(layer, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        overlay = Overlay(layer, edges, gradient)
    }

    fun restore() {
        val layer = overlay?.view ?: return
        overlay = null
        (layer.parent as? ViewGroup)?.removeView(layer)
    }

}
