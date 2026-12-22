// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.function.Supplier

internal fun Config.floatingDetail(host: String): Boolean = when (host) {
    UNITED_VIDEO, UNITED_PLAYLIST, STORY_ACTIVITY, "com.bilibili.video.videodetail.VideoDetailsActivity" ->
        b("VIDEO_GLASS_BOTTOM_BAR")
    else -> b("DYNAMIC_GLASS_BOTTOM_BAR")
}

/** Resolve the controls exposed by each host page and give them the navigation space they own. */
internal class DetailNavigationInsets(private val activity: Activity, private val settings: Supplier<Config>) {
    private enum class Surface(val fixed: Boolean) {
        Controls(true), List(false), Overlay(false)
    }

    private val host = activity.javaClass.name
    private val live = host == "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3"
    private val video = host in setOf(UNITED_VIDEO, UNITED_PLAYLIST, "com.bilibili.video.videodetail.VideoDetailsActivity")
    private val controls = id("bottom_controllers_group")
    private val interactions = id("interaction_container")
    private val guide = if (live) id("chronos_guide_card_root_view") else 0
    private val business = if (live) id("business_container") else 0
    private val banners = id("live_operation_banner_container")
    private val replies = id("cmt3_fake_input_bar_container")
    private val introduction = id("recycler")
    private val active = IdentityHashMap<ViewGroup, Adjustment>()
    private val dimensions = WeakHashMap<ViewGroup, DetailInsetState>()

    private fun id(name: String): Int = activity.resources.externalIdentifier(name, "id", activity.packageName)

    fun bind(content: View): Boolean = live || video || floatingSurface(content)

    fun floatingSurface(content: View?): Boolean = content != null && DetailFloatingBarHook.findBar(activity, content) != null

    fun floating(): Boolean = Build.VERSION.SDK_INT >= 33 && settings.get().floatingDetail(activity.javaClass.name)

    fun darkSurface(): Boolean = live

    fun videoSurface(): Boolean = video

    fun apply(content: View, inset: Int): Boolean {
        val targets = LinkedHashMap<ViewGroup, Surface>()
        val floatingDock = floating()
        if (live) {
            choose(targets, content, controls, Surface.Controls)
            choose(targets, content, interactions, Surface.Overlay)
            choose(targets, content, guide, Surface.Overlay)
            choose(targets, content, banners, Surface.Overlay)
        }
        if (video) {
            if (!floatingDock) choose(targets, content, replies, Surface.Controls)
            choose(targets, content, introduction, Surface.List)
        }
        if (!live && !video && !floatingDock) {
            DetailFloatingBarHook.findBar(activity, content)?.let { targets[it] = Surface.Controls }
        }

        var dirty = false
        val stale = active.keys.filter { targets[it] != active[it]?.surface }
        for (target in stale) dirty = active.remove(target)!!.clear() || dirty
        for ((view, kind) in targets) {
            val adjustment = active.getOrPut(view) {
                Adjustment(view, kind, dimensions.getOrPut(view, ::DetailInsetState), copyControlBackground = !live)
            }
            dirty = adjustment.occupy(inset) || dirty
        }
        return dirty
    }

    private fun choose(targets: MutableMap<ViewGroup, Surface>, root: View, id: Int, kind: Surface) {
        if (id == 0) return
        val group = paintedOrder(root).firstOrNull { it.id == id } as? ViewGroup ?: return
        if (!group.isLaidOut || group.layoutParams == null) return
        // The host animates chat padding when a guide card appears. Inset the dedicated
        // wrappers instead. Keep the old chat fallback if the host changes its hierarchy.
        if (live && (id == interactions || id == guide)) {
            val layer = group.parent as? ViewGroup
            if (business != 0 && layer?.childCount == 1 && (layer.parent as? View)?.id == business) {
                targets[layer] = kind
                return
            }
            if (id == guide) return
        }
        if (kind == Surface.List && generateSequence<Class<*>>(group.javaClass) { it.superclass }
                .none { it.name == "androidx.recyclerview.widget.RecyclerView" }) return
        targets[group] = kind
    }

    // Dialogs and rotated pager pages can reuse IDs. Prefer the visible child painted last.
    private fun paintedOrder(root: View): Sequence<View> = sequence {
        if (!root.isShown) return@sequence
        if (root is ViewGroup) {
            for (index in root.childCount - 1 downTo 0) yieldAll(paintedOrder(root.getChildAt(index)))
        }
        yield(root)
    }

    fun restore() {
        active.values.forEach { it.clear() }
        active.clear()
    }

    private class Adjustment(
        private val view: ViewGroup,
        val surface: Surface,
        private val metrics: DetailInsetState,
        private val copyControlBackground: Boolean
    ) {
        private val initialClip = view.clipToPadding
        private val touchInset = NavigationTouchSafety.Reservation()
        private var fill: Drawable? = null

        fun occupy(inset: Int): Boolean {
            val params = view.layoutParams ?: return false
            metrics.apply(view.paddingBottom, params.height, view.height, inset, surface.fixed)
            var changed = false
            if (surface.fixed && copyControlBackground && view.background == null) {
                val drawable = descendantBackground(view)
                if (drawable != null) {
                    fill = drawable.constantState?.newDrawable(view.resources)?.mutate() ?: drawable
                    view.background = fill
                    changed = true
                }
            }
            changed = updatePadding(metrics.lastPadding) || changed
            if (params.height != metrics.lastHeight) {
                params.height = metrics.lastHeight
                view.layoutParams = params
                changed = true
            }
            if (surface == Surface.List && view.clipToPadding) {
                view.clipToPadding = false
                changed = true
            }
            touchInset.place(view, inset.takeIf { surface.fixed } ?: 0)
            return changed
        }

        fun clear(): Boolean {
            touchInset.release()
            if (!metrics.applied) return false
            metrics.restored()
            var changed = false
            if (fill != null && view.background === fill) {
                view.background = null
                changed = true
            }
            fill = null
            if (view.paddingBottom == metrics.lastPadding) changed = updatePadding(metrics.padding) || changed
            val params = view.layoutParams
            if (params != null && params.height == metrics.lastHeight && params.height != metrics.height) {
                params.height = metrics.height
                view.layoutParams = params
                changed = true
            }
            if (surface == Surface.List && initialClip && !view.clipToPadding) {
                view.clipToPadding = true
                changed = true
            }
            return changed
        }

        private fun updatePadding(bottom: Int): Boolean {
            if (bottom == view.paddingBottom) return false
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bottom)
            return true
        }

        private fun descendantBackground(group: ViewGroup): Drawable? {
            for (index in 0 until group.childCount) {
                val child = group.getChildAt(index)
                val drawable = child.background ?: (child as? ViewGroup)?.let(::descendantBackground)
                if (drawable != null) return drawable
            }
            return null
        }
    }
}
