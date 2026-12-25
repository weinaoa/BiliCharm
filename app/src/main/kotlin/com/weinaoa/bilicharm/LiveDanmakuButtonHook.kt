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
import androidx.core.view.isInvisible
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import java.util.WeakHashMap

/** The portrait player puts fullscreen on a resident layer and danmaku on its transient controls. */
internal class LiveDanmakuButtonHook(private val settings: () -> Config) : HookActivityLifecycle() {
    private val rooms = mutableMapOf<Activity, Room>()

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3") return
        val config = settings()
        if (!FeatureProbe.DANMAKU_BUTTON.enabled(config) && !FeatureProbe.FULLSCREEN_BUTTON.enabled(config) &&
            !LiveComponent.FULLSCREEN.hidden(config)) return
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        rooms.getOrPut(activity) { Room(root) }
    }

    override fun onActivityPaused(activity: Activity) { rooms.remove(activity)?.close() }
    override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)

    private inner class Room(val root: View) : ViewTreeObserver.OnGlobalLayoutListener {
        private val observer = root.viewTreeObserver
        private val shifted = WeakHashMap<View, Float>()
        private val hidden = mutableSetOf<View>()
        private val originalAlpha = mutableMapOf<View, Float>()
        private val hideThisPass = mutableSetOf<View>()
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
                val config = settings()
                val align = FeatureProbe.DANMAKU_BUTTON.enabled(config)
                val follow = FeatureProbe.FULLSCREEN_BUTTON.enabled(config)
                val hideIcon = LiveComponent.FULLSCREEN.hidden(config)
                if ((!align && !follow && !hideIcon) ||
                    root.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) {
                    restore()
                    return
                }
                if (!align) restoreOffsets()
                val pager = root.findViewById<ViewGroup>(pagerId)
                val list = pager?.children?.filterIsInstance<ViewGroup>()?.singleOrNull()
                hideThisPass.clear()
                if (list != null) {
                    for (page in list.children) {
                        val player = page.findViewById<ViewGroup>(parentId) ?: continue
                        if (player.isShown && player.width > 0) inspect(player, align, follow, hideIcon)
                    }
                }
                syncVisibility(hideIcon)
            } catch (e: Exception) {
                close()
                unsupported(e.javaClass.simpleName)
            }
        }

        private fun inspect(player: ViewGroup, align: Boolean, follow: Boolean, hideIcon: Boolean) {
            val controls = player.children.singleOrNull { it.id == controllerId } ?: return
            val bottom = controls.findViewById<View>(bottomId) as? LinearLayout ?: return
            val row = bottom.children.singleOrNull { it.id == rowId } as? LinearLayout ?: return
            if (row.childCount < 2 || row.findViewById<View>(inputId) != null) return
            val button = row.getChildAt(row.childCount - 2)
            val gap = bottom.width - row.width
            if (gap <= 0) restore(button)
            if (!follow && !hideIcon && (gap <= 0 || !row.isShown)) return

            // The last slot is empty to make room for the separate fullscreen button.
            // Both clickable frames get new generated IDs on each rotation.
            val resident = player.children.singleOrNull { it.id == residentId } ?: return
            val fixed = resident.findViewById<View>(fixedId) as? LinearLayout ?: return
            if (!fixed.isShown || bottom.width != player.width || fixed.width != player.width ||
                bottom.left != 0 || fixed.left != 0 || row.left != 0 || bottom.top + row.top != fixed.top) return
            val full = fixed.children.singleOrNull { it.isVisible || (it.isInvisible && it in hidden) } ?: return
            val slot = row.getChildAt(row.childCount - 1)
            if (slot !is LinearLayout || slot.isNotEmpty() || slot.isClickable || !slot.isVisible ||
                !imageButton(full) || !imageButton(button) || !button.isVisible) {
                unsupported("unexpected portrait controls")
                return
            }

            if (slot.right != row.width || slot.left != button.right || full.right != fixed.width ||
                !LiveButtonLayout.paired(gap, full.left - button.right, button.width, slot.width, full.width)) {
                restore(button)
                return
            }
            if (hideIcon || (follow && !button.isShown)) hideThisPass.add(full)
            if (!align || gap <= 0 || !button.isShown) return
            // Layout bounds exclude translation. Never accumulate offsets or overwrite a host animation.
            if (button.translationX != (shifted[button] ?: 0f)) return
            if (button.translationX != gap.toFloat()) {
                shifted[button] = gap.toFloat()
                button.translationX = gap.toFloat()
                FeatureProbe.DANMAKU_BUTTON.applied()
            }
        }

        private fun imageButton(view: View) = view is FrameLayout && view.isClickable &&
            view.childCount == 1 && view.getChildAt(0) is ImageView

        private fun syncVisibility(hideIcon: Boolean) {
            // INVISIBLE keeps the slot measured but removes its touch target. Release recycled
            // buttons and never undo a GONE state set by the host during rotation.
            hidden.removeAll { view ->
                if (!hideIcon && view in hideThisPass) return@removeAll false
                if (view.isInvisible) view.isVisible = true
                true
            }
            originalAlpha.entries.removeAll { (view, alpha) ->
                if (hideIcon && view in hideThisPass) return@removeAll false
                if (view.alpha == 0f) view.alpha = alpha
                true
            }
            for (view in hideThisPass) {
                if (!view.isVisible) continue
                // Component hiding keeps the original hit target, even with the controls closed.
                if (hideIcon) {
                    if (view.alpha != 0f) {
                        originalAlpha[view] = view.alpha
                        view.alpha = 0f
                        LiveComponent.FULLSCREEN.applied()
                    }
                    continue
                }
                hidden.add(view)
                view.isInvisible = true
                FeatureProbe.FULLSCREEN_BUTTON.applied()
            }
        }

        private fun restore(button: View) {
            val offset = shifted.remove(button) ?: return
            if (button.translationX == offset) button.translationX = 0f
        }

        private fun restoreOffsets() {
            if (shifted.isNotEmpty()) shifted.keys.toList().forEach(::restore)
        }

        private fun restore() {
            restoreOffsets()
            hideThisPass.clear()
            syncVisibility(false)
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
    fun paired(shortfall: Int, gap: Int, button: Int, slot: Int, fullscreen: Int): Boolean =
        button > 0 && gap in 0..button && shortfall == gap && button == slot && button == fullscreen
}
