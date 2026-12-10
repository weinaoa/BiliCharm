/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup

/** A retained display list must not replay the player's surface-position callbacks. */
internal object DetailBackdropSource {
    fun find(bar: View, overlayParent: View): View? {
        var source: View? = null
        var ancestor = bar.parent as? View
        // The overlay is a decor child. Retain only its native sibling subtree,
        // even when create() runs before our ComposeView has been attached.
        while (ancestor != null && ancestor !== overlayParent) {
            if (containsSurface(ancestor)) break
            source = ancestor
            ancestor = ancestor.parent as? View
        }
        return source
    }

    private fun containsSurface(view: View): Boolean {
        // Include hidden/lazy surfaces: their RenderNodes still belong to this subtree.
        // TextureView belongs to this window's display list. SurfaceView owns a
        // separate surface whose position callbacks must not be replayed here.
        if (view is SurfaceView) return true
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (containsSurface(view.getChildAt(index))) return true
            }
        }
        return false
    }
}
