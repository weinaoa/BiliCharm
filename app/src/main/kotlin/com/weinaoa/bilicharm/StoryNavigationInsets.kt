// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import kotlin.math.roundToInt

/** Keep the pager full height and move only the controls that intersect the system gesture area. */
internal class StoryNavigationInsets(activity: Activity) {
    private val pagerId = activity.storyId("story_view_pager")
    private val videoId = activity.storyId("video_view")
    private val bottomShadeId = activity.storyId("story_ctrl_bg_bottom")
    private val controllerId = activity.storyId("video_controller")
    private val bottomRowId = activity.storyId("story_ctrl_bottom_layer")
    private val controlIds = listOf("story_ctrl_layer_danmaku", "story_ctrl_screen")
        .map(activity::storyId).filter { it > 0 }.toSet()
    private val controls = linkedMapOf<View, Control>()
    private val rows = linkedMapOf<View, BottomRow>()
    private val shades = linkedMapOf<View, Shade>()
    private val touchInset = NavigationTouchSafety.Reservation()
    private var pager: ViewGroup? = null
    private var observer: ViewTreeObserver? = null
    private var needsScan = true
    private val layout = ViewTreeObserver.OnGlobalLayoutListener { needsScan = true }
    private val location = IntArray(2)

    fun bind(content: View): Boolean {
        val next = if (pagerId > 0 && controllerId > 0 && controlIds.isNotEmpty()) {
            content.findViewById<View>(pagerId) as? ViewGroup
        } else null
        if (next !== pager) {
            restore()
            if (next != null) {
                pager = next
                observer = next.viewTreeObserver.also { it.addOnGlobalLayoutListener(layout) }
            }
        }
        return pager != null
    }

    fun apply(content: View, windowBottom: Int, inset: Int): Boolean {
        val viewport = pager ?: return false
        if (needsScan) scan(viewport)
        val overlap = (bottomOf(viewport) - (windowBottom - inset)).coerceIn(0, inset)
        touchInset.place(content, overlap)
        val video = content.findViewById<View>(videoId)
        val paintsToBottom = video != null && video.height > 0 && bottomOf(video) >= bottomOf(viewport)
        for ((view, shade) in shades) {
            if (paintsToBottom) shade.extend(view) else shade.restore(view)
        }
        var layoutChanged = false
        for ((view, row) in rows) {
            val tallestControl = row.controls.maxOfOrNull { it.height } ?: continue

            layoutChanged = row.fit(view, tallestControl + overlap) || layoutChanged
        }
        for ((view, control) in controls) {
            val baseline = control.baseline(view)
            val nativeBottom = bottomOf(view) + (baseline - view.translationY).roundToInt()
            val safeBottom = bottomOf(control.controller) - overlap
            val offset = (nativeBottom - safeBottom).coerceIn(0, overlap)
            control.place(view, baseline - offset)
        }
        return layoutChanged
    }

    private fun scan(viewport: ViewGroup) {
        needsScan = false
        val stale = controls.keys.toMutableSet()
        val staleRows = rows.keys.toMutableSet()
        val staleShades = shades.keys.toMutableSet()
        rows.values.forEach { it.controls.clear() }
        fun visit(view: View, controller: View?, bottomRow: BottomRow?) {
            val owner = if (view.id == controllerId) view else controller
            if (owner != null && view.id == bottomShadeId && view.background is BitmapDrawable) {
                staleShades.remove(view)
                shades.getOrPut(view, ::Shade)
            }
            val row = if (owner != null && bottomRowId > 0 && view.id == bottomRowId) {
                staleRows.remove(view)
                rows.getOrPut(view, ::BottomRow)
            } else bottomRow
            if (view.id in controlIds && owner != null) {
                if (controls[view]?.controller !== owner) {
                    controls[view]?.restore(view)
                    controls[view] = Control(owner)
                }
                stale.remove(view)
                row?.controls?.add(view)
            } else if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index), owner, row)
            }
        }
        visit(viewport, null, null)
        for (view in stale) controls.remove(view)?.restore(view)
        for (view in staleRows) rows.remove(view)?.restore(view)
        for (view in staleShades) shades.remove(view)?.restore(view)
    }

    private fun bottomOf(view: View): Int {
        view.getLocationInWindow(location)
        return location[1] + view.height
    }

    fun restore() {
        observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layout)
        observer = null
        pager = null
        needsScan = true
        touchInset.release()
        controls.forEach { (view, control) -> control.restore(view) }
        controls.clear()
        rows.forEach { (view, row) -> row.restore(view) }
        rows.clear()
        shades.forEach { (view, shade) -> shade.restore(view) }
        shades.clear()
    }

    /** Stretch the original scrim behind the controls while keeping its upper edge anchored. */
    private class Shade {
        private var nativeScale = 1f
        private var nativeTranslation = 0f
        private var writtenScale: Float? = null
        private var writtenTranslation: Float? = null

        fun extend(view: View) {
            val parent = view.parent as? View ?: return
            if (view.height <= 0 || view.bottom >= parent.height) return restore(view)
            if (view.scaleY != writtenScale) nativeScale = view.scaleY
            if (view.translationY != writtenTranslation) nativeTranslation = view.translationY
            val scale = nativeScale * (parent.height - view.top) / view.height
            val translation = nativeTranslation + (scale - nativeScale) * view.pivotY
            writtenScale = scale
            writtenTranslation = translation
            if (view.scaleY != scale) view.scaleY = scale
            if (view.translationY != translation) view.translationY = translation
        }

        fun restore(view: View) {
            if (view.scaleY == writtenScale) view.scaleY = nativeScale
            if (view.translationY == writtenTranslation) view.translationY = nativeTranslation
            writtenScale = null
            writtenTranslation = null
        }
    }

    private class BottomRow {
        val controls = mutableListOf<View>()
        private var originalHeight = 0
        private var writtenHeight: Int? = null

        fun fit(view: View, minimumHeight: Int): Boolean {
            val params = view.layoutParams ?: return false
            if (params.height <= 0) return false
            if (params.height != writtenHeight) originalHeight = params.height
            val height = maxOf(originalHeight, minimumHeight)
            writtenHeight = height
            if (params.height == height) return false
            params.height = height
            view.layoutParams = params
            return true
        }

        fun restore(view: View) {
            val params = view.layoutParams ?: return
            if (params.height == writtenHeight && params.height != originalHeight) {
                params.height = originalHeight
                view.layoutParams = params
            }
        }
    }

    private class Control(val controller: View) {
        private var original = 0f
        private var written: Float? = null

        fun baseline(view: View): Float {
            if (view.translationY != written) original = view.translationY
            return original
        }

        fun place(view: View, translation: Float) {
            written = translation
            if (view.translationY != translation) view.translationY = translation
        }

        fun restore(view: View) {
            if (view.translationY == written) view.translationY = original
        }
    }
}

private fun Activity.storyId(name: String): Int = resources.externalIdentifier(name, "id", packageName)
