// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import java.util.WeakHashMap

/** A landscape inset sometimes survives on ll_bottom after the resident layer has reset. */
internal class LiveDanmakuButtonHook(private val settings: () -> Config) : HookActivityLifecycle() {
    private val rooms = mutableMapOf<Activity, Room>()

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3" ||
            !FeatureProbe.DANMAKU_BUTTON.enabled(settings())) return
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        rooms.getOrPut(activity) { Room(root) }
    }

    override fun onActivityPaused(activity: Activity) { rooms.remove(activity)?.close() }
    override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)

    private inner class Room(val root: View) : ViewTreeObserver.OnGlobalLayoutListener {
        private val observer = root.viewTreeObserver
        private val shifted = WeakHashMap<View, Float>()
        private fun id(name: String) = root.resources.externalIdentifier(name, "id", root.context.packageName)
        private val pagerId = id("rv_room_list")
        private val parentId = id("player_controller_parent")
        private val controllerId = id("player_controller")
        private val residentId = id("player_resident_controller")
        private val bottomId = id("ll_bottom")
        private val rowId = id("ll_bottom_area")
        private val fixedId = id("bottom_area")
        private val inputId = id("live_room_landscape_input_view")
        private var reported = false

        init {
            if (0 in intArrayOf(pagerId, parentId, controllerId, residentId, bottomId, rowId, fixedId, inputId)) {
                unsupported("missing resources")
            } else {
                observer.addOnGlobalLayoutListener(this)
                onGlobalLayout()
            }
        }

        override fun onGlobalLayout() {
            try {
                if (!FeatureProbe.DANMAKU_BUTTON.enabled(settings()) ||
                    root.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) {
                    restore()
                    return
                }
                val pager = root.findViewById<ViewGroup>(pagerId) ?: return
                val list = pager.children.filterIsInstance<ViewGroup>().singleOrNull() ?: return
                for (page in list.children) {
                    val player = page.findViewById<ViewGroup>(parentId) ?: continue
                    if (player.isShown && player.width > 0) inspect(player)
                }
            } catch (e: Exception) {
                close()
                unsupported(e.javaClass.simpleName)
            }
        }

        private fun inspect(player: ViewGroup) {
            val controls = player.children.singleOrNull { it.id == controllerId } ?: return
            val bottom = controls.findViewById<View>(bottomId) as? LinearLayout ?: return
            val row = bottom.children.singleOrNull { it.id == rowId } as? LinearLayout ?: return
            if (!row.isShown || row.childCount < 2 || row.findViewById<View>(inputId) != null) return
            val button = row.getChildAt(row.childCount - 2)
            val gap = bottom.width - row.width
            if (gap <= 0) {
                restore(button)
                return
            }

            // The last slot is empty to make room for the separate fullscreen button.
            // Both clickable frames get new generated IDs on each rotation.
            val resident = player.children.singleOrNull { it.id == residentId } ?: return
            val fixed = resident.findViewById<View>(fixedId) as? LinearLayout ?: return
            if (!fixed.isShown || bottom.width != player.width || fixed.width != player.width ||
                bottom.left != 0 || fixed.left != 0 || row.left != 0 || bottom.top + row.top != fixed.top) return
            val full = fixed.children.singleOrNull { it.isVisible } ?: return
            val slot = row.getChildAt(row.childCount - 1)
            if (slot !is LinearLayout || slot.isNotEmpty() || slot.isClickable || !slot.isVisible ||
                !imageButton(full) || !imageButton(button)) {
                unsupported("unexpected portrait controls")
                return
            }

            // Layout bounds exclude translation. Never accumulate offsets or overwrite a host animation.
            if (button.translationX != (shifted[button] ?: 0f)) return
            if (slot.right != row.width || slot.left != button.right || full.right != fixed.width ||
                !LiveButtonLayout.matches(gap, full.left - button.right, button.width, slot.width, full.width)) {
                restore(button)
                return
            }
            if (button.translationX != gap.toFloat()) {
                shifted[button] = gap.toFloat()
                button.translationX = gap.toFloat()
                FeatureProbe.DANMAKU_BUTTON.applied()
            }
        }

        private fun imageButton(view: View) = view is FrameLayout && view.isClickable &&
            view.isVisible && view.childCount == 1 && view.getChildAt(0) is ImageView

        private fun restore(button: View) {
            val offset = shifted.remove(button) ?: return
            if (button.translationX == offset) button.translationX = 0f
        }

        private fun restore() {
            if (shifted.isNotEmpty()) shifted.keys.toList().forEach(::restore)
        }

        private fun unsupported(reason: String) {
            if (!reported) HookRuntime.log("LIVE_DANMAKU_BUTTON_UNSUPPORTED: $reason")
            reported = true
        }

        fun close() {
            if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
            restore()
        }
    }
}

internal object LiveButtonLayout {
    // The button must stay inside its row for hit testing and clipping.
    fun matches(shortfall: Int, gap: Int, button: Int, slot: Int, fullscreen: Int): Boolean =
        gap in 1..button && shortfall == gap && button == slot && button == fullscreen
}
