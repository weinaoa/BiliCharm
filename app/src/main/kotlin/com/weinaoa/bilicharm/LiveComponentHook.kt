// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import com.weinaoa.bilicharm.LiveComponent.*
import java.util.WeakHashMap

/** Restrict every lookup to the room pager. The underlying host recycles adjacent rooms. */
internal class LiveComponentHook(private val settings: () -> Config) : HookActivityLifecycle() {
    private val rooms = mutableMapOf<Activity, Room>()

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3") return
        val config = settings()
        val hide = config.b(LiveComponent.ENABLED) && config.liveComponents.any {
            it != JOIN && it != LIKE && it != CHAT_TOGGLE && it != MEDAL && it != GUARD_STICKER && it != FULLSCREEN
        }
        if (!hide && !config.b(LiveNameFit.MARQUEE)) return onActivityStopped(activity)
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        rooms.getOrPut(activity) { Room(content) }.refresh()
    }

    // Keep the native rank chips in their current slots until the rank entries also detach.
    override fun onActivityStopped(activity: Activity) { rooms.remove(activity)?.close() }
    override fun onActivityDestroyed(activity: Activity) = onActivityStopped(activity)

    private inner class Room(val root: View) : ViewTreeObserver.OnGlobalLayoutListener {
        private val ids = mutableMapOf<String, Int>()
        private val hidden = WeakHashMap<View, Int>()
        private val header = LiveHeader()
        private var broadcast: LiveGiftBroadcast? = null
        private var broadcastUnsupported = false
        private val observer = root.viewTreeObserver
        private var failed = false
        private var previous: Config? = null

        init { observer.addOnGlobalLayoutListener(this) }

        private fun View.child(name: String): View? {
            val id = ids.getOrPut(name) { resources.externalIdentifier(name, "id", context.packageName) }
            return if (id == 0) null else findViewById(id)
        }

        private fun hide(view: View?, option: LiveComponent) {
            if (view == null || view.isGone) return
            hidden[view] = view.visibility
            view.visibility = View.GONE
            option.applied()
        }

        override fun onGlobalLayout() = refresh()

        fun refresh() {
            if (failed) return
            try {
                val config = settings()
                if (previous !== config) {
                    if (previous?.values != config.values) restore()
                    previous = config
                }
                header.beginLayout()
                val pager = root.child("rv_room_list") as? ViewGroup ?: return header.endLayout()
                for (i in 0 until pager.childCount) {
                    val page = pager.getChildAt(i)
                    val room = page.child("business_container") ?: continue
                    val player = if (LiveNameFit.needed(config))
                        page.child("player_biz_container") else null
                    applyRoom(room, config, player)
                }
                header.endLayout()
            } catch (error: Exception) {
                failed = true
                restore()
                HookRuntime.log("LIVE_COMPONENT_LAYOUT_UNSUPPORTED: ${error.javaClass.simpleName}")
            }
        }

        private fun applyController(controller: View, config: Config, player: View?) {
            val bar = controller.child("ll_bottom_area") as? ViewGroup
            if (bar?.child("live_room_landscape_input_view") != null) {
                // The landscape buttons have generated IDs. Resolve each direct wrapper by its content.
                fun button(marker: String): View? = (0 until bar.childCount).map(bar::getChildAt)
                    .singleOrNull { it.child(marker) != null }
                if (PANEL.hidden(config)) hide(button("rv_outer_panel"), PANEL)
                if (QUICK_GIFT.hidden(config)) hide(button("v_speedy_send_progress"), QUICK_GIFT)
                if (GIFT.hidden(config)) hide(button("send_gift_layout"), GIFT)
            }
            header.apply(config, controller.child("fl_rank_lynx"), controller.child("ll_left_area"), null, player,
                fullscreen = true)
        }

        private fun applyRoom(room: View, config: Config, player: View?) {
            val controller = room.child("player_controller")?.child("rl_widget")
            if (controller != null) applyController(controller, config, player)
            val bar = room.child("bottom_controllers_group")
            if (bar?.child("input_layout") != null) {
                if (PANEL.hidden(config)) hide(bar.child("live_outer_panel"), PANEL)
                if (QUICK_GIFT.hidden(config)) hide(bar.child("fr_speedy_send_gift"), QUICK_GIFT)
                if (GIFT.hidden(config)) hide(bar.child("send_gift_layout"), GIFT)
            }
            if (GIFT_BROADCAST.hidden(config) && !broadcastUnsupported)
                room.child("notice_layout")?.let(::hideGiftBroadcast)
            if (PROMOTION.hidden(config)) hide(room.child("live_operation_banner_container"), PROMOTION)
            if (EFFECT.hidden(config)) {
                val stream = room.child("live_prop_stream")
                hide(stream?.child("fl_entry_container"), EFFECT)
                hide(stream?.child("enter_room_layout"), EFFECT)
            }
            if (HOT.hidden(config)) hide(room.child("hot_rank_view"), HOT)
            if (POPULAR.hidden(config)) hide(room.child("pop_rank_view"), POPULAR)
            if (AUDIENCE.hidden(config)) hide(room.child("fl_rank"), AUDIENCE)
            header.apply(config, room.child("fl_rank_lynx"), room.child("ll_lynx_top_left_second_line"),
                room.child("top_operation_right_lynx_container"), player)
        }

        private fun hideGiftBroadcast(view: View) {
            if (!view.isVisible) return
            try {
                val matcher = broadcast ?: LiveGiftBroadcast(view.javaClass).also { broadcast = it }
                if (!matcher.matches(view)) return
                // The host reuses this view. Keep its animator and end callback running so
                // the next notice can bind normally, without restoring an expired banner.
                view.isInvisible = true
                GIFT_BROADCAST.applied()
            } catch (error: Exception) {
                broadcastUnsupported = true
                FeatureProbe.HIDE_GIFT_BROADCAST.failed("无法识别全站礼物播报")
                HookRuntime.log("LIVE_GIFT_BROADCAST_UNSUPPORTED: ${error.javaClass.simpleName}")
            }
        }

        private fun restore() {
            hidden.forEach { (view, old) -> if (view.isGone) view.visibility = old }
            hidden.clear()
            header.restore()
        }

        fun close() {
            (if (observer.isAlive) observer else root.viewTreeObserver).removeOnGlobalLayoutListener(this)
            restore()
        }
    }
}
