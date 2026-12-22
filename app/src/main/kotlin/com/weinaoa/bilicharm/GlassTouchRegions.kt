/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.util.WeakHashMap

/** Keep touch ownership on the actual capsules, including while their window moves. */
internal object GlassTouchRegions {
    private val owners=WeakHashMap<View,MutableMap<String,Rect>>()
    // Compose may still cache the previous frame's window transform while the
    // pager is moving. Only convert to screen space when dispatching the touch.
    fun publishLocal(owner: View, key: String, bounds: Rect) {
        owners.getOrPut(owner) { mutableMapOf() }[key] = bounds
    }
    fun remove(owner: View,key: String) { owners[owner]?.remove(key) }
    fun clear(owner: View) { owners.remove(owner) }
    fun regions(root: View): List<Rect> = buildList {
        owners.forEach { (owner,bounds) ->
            var ancestor: View?=owner
            while(ancestor!=null && ancestor!==root) ancestor=ancestor.parent as? View
            if(ancestor===root && owner.isShown) {
                val at=IntArray(2);owner.getLocationOnScreen(at)
                bounds.values.forEach { local -> add(Rect(local).apply { offset(at[0],at[1]) }) }
            }
        }
    }
}

/** HyperModifier leaves space around the capsules for gestures on the underlying page. */
internal class GlassTouchFrame(context: Context) : FrameLayout(context) {
    var interactive = true
    private var forwarding = false

    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            if (!isShown || alpha <= 0f || GlassTouchRegions.regions(this).none {
                    insideGlassCapsule(event.rawX - it.left, event.rawY - it.top, it.width(), it.height())
                }) return false
            // A visible but temporarily disabled dock still occludes its native siblings.
            parent?.requestDisallowInterceptTouchEvent(true)
            forwarding = interactive && super.dispatchTouchEvent(event)
        } else if (forwarding) {
            if (!interactive || !isShown) {
                forwarding = false
                val cancel = MotionEvent.obtain(event)
                try {
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                } finally {
                    cancel.recycle()
                }
            } else {
                super.dispatchTouchEvent(event)
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) forwarding = false
            }
        }
        // Returning false on DOWN asks the decor to dispatch the same tap to the list.
        return true
    }
}

internal fun insideGlassCapsule(x: Float, y: Float, width: Int, height: Int): Boolean {
    if (x < 0f || y < 0f || x >= width || y >= height) return false
    val radius = minOf(width, height) / 2f
    val dx = x - x.coerceIn(radius, width - radius)
    val dy = y - y.coerceIn(radius, height - radius)
    return dx * dx + dy * dy <= radius * radius
}
