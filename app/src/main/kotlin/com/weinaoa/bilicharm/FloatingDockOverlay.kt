/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.*
import android.widget.FrameLayout

/** HyperModifier's in-tree overlay: native content and retained glass share one frame. */
@androidx.annotation.RequiresApi(33)
class FloatingDockOverlay(
    private val activity: Activity,
    private val decor: ViewGroup = activity.window.decorView as ViewGroup
) {
    private var fraction = 0f
    private var sheetOffset = 0f
    private var requestedVisible = true
    private var requestedInteractive = true
    private val root = object : FrameLayout(activity) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!requestedVisible || !requestedInteractive || fraction >= .999f) return false
            if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                GlassTouchRegions.regions(this).none { bounds ->
                    val x = event.rawX; val y = event.rawY
                    val radius = minOf(bounds.width(), bounds.height()) / 2f
                    val cx = x.coerceIn(bounds.left + radius, bounds.right - radius)
                    val cy = y.coerceIn(bounds.top + radius, bounds.bottom - radius)
                    bounds.contains(x.toInt(), y.toInt()) &&
                        (x-cx)*(x-cx)+(y-cy)*(y-cy) <= radius*radius
                }) return false
            return super.dispatchTouchEvent(event)
        }
    }.apply { clipChildren = false; clipToPadding = false }
    private val content = FrameLayout(activity).apply { clipChildren = false; clipToPadding = false }
    private var attached = false
    private var overlayHeight = 0
    init { root.addView(content, FrameLayout.LayoutParams(-1, -1)) }
    fun content(): FrameLayout = content
    fun surface(): View = root
    fun translation(): Float = root.translationY
    fun layout(safe: Int, lift: Float = 0f, heightDp: Float = 54f) {
        val height = NavigationHostMetrics.height(heightDp,safe,lift,activity.resources.displayMetrics.density)
        if (!attached) {
            decor.addView(root, FrameLayout.LayoutParams(-1,height,Gravity.BOTTOM))
            attached = true
        } else if (overlayHeight != height) {
            root.layoutParams = FrameLayout.LayoutParams(-1,height,Gravity.BOTTOM)
        } else return
        overlayHeight = height
        sync()
    }
    fun sheetOffset(value: Float) {
        if (sheetOffset == value) return
        sheetOffset = value
        sync()
    }
    fun collapse(value: Float) {
        val next = value.coerceIn(0f, 1f)
        if (fraction == next) return
        fraction = next
        sync()
    }
    fun visible(value: Boolean) {
        if (requestedVisible == value) return
        requestedVisible = value
        sync()
    }
    fun interactive(value: Boolean) {
        if (requestedInteractive == value) return
        requestedInteractive = value
        sync()
    }
    fun isVisible() = root.visibility == View.VISIBLE
    private fun sync() {
        val shown = requestedVisible && fraction < .999f
        root.alpha = HomeBarSync.opacity(fraction)
        root.visibility = if (shown) View.VISIBLE else View.INVISIBLE
        root.translationY = dockTranslation(sheetOffset, overlayHeight, activity.resources.displayMetrics.density, fraction)
        root.importantForAccessibility = if (shown && requestedInteractive) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    fun release() {
        (root.parent as? ViewGroup)?.removeView(root)
        attached = false
    }
}
