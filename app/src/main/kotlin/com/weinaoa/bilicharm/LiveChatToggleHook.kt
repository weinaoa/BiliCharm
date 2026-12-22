/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import java.util.function.Supplier

/** The tablet player moves the same handle when chat expands or collapses. */
internal class LiveChatToggleHook(private val settings: Supplier<Config>) : HookActivityLifecycle() {
    private val rooms = mutableMapOf<Activity, Room>()

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3") return
        if (!LiveComponent.CHAT_TOGGLE.hidden(settings.get())) return
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        fun id(name: String) = root.resources.externalIdentifier(name, "id", activity.packageName)
        val business = id("business_container")
        val handle = id("live_room_size_controller")
        if (business == 0 || handle == 0) {
            HookRuntime.log("LIVE_CHAT_TOGGLE_UNSUPPORTED")
            return
        }
        rooms.getOrPut(activity) { Room(root, business, handle) }
    }

    override fun onActivityPaused(activity: Activity) {
        rooms.remove(activity)?.close()
    }

    private inner class Room(val root: View, val business: Int, val handle: Int) :
        ViewTreeObserver.OnGlobalLayoutListener {
        private var hidden: View? = null
        private var originalAlpha = 1f
        private var reported = false

        init {
            root.viewTreeObserver.addOnGlobalLayoutListener(this)
            onGlobalLayout()
        }

        override fun onGlobalLayout() {
            val config = root.resources.configuration
            if (!LiveComponent.CHAT_TOGGLE.hidden(settings.get()) || config.smallestScreenWidthDp < 600 ||
                config.orientation != Configuration.ORIENTATION_LANDSCAPE) {
                restore()
                return
            }
            val target = root.findViewById<View>(business)?.findViewById<View>(handle)
            if (target !== hidden) restore()
            if (target == null) return
            if (target !is LinearLayout || !target.isClickable || target.childCount != 0) {
                if (!reported) HookRuntime.log("LIVE_CHAT_TOGGLE_UNSUPPORTED: unexpected handle")
                reported = true
                return
            }
            // Keep native touch handling, accessibility and layout in both panel states.
            if (target.alpha != 0f) {
                originalAlpha = target.alpha
                hidden = target
                target.alpha = 0f
                FeatureProbe.CHAT.applied()
            }
        }

        private fun restore() {
            hidden?.let { if (it.alpha == 0f) it.alpha = originalAlpha }
            hidden = null
        }

        fun close() {
            root.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            restore()
        }
    }
}
