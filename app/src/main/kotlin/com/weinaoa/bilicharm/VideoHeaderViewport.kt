// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.ViewGroup

/** Extend only the verified video pager; the player and bottom anchors remain host-owned. */
internal class VideoHeaderViewport private constructor(
    private val pager: ViewGroup,
    private val tabId: Int,
    introId: Int,
    commentsId: Int,
    val headerHeight: Int
) {
    private val params = pager.layoutParams
    private val below = Reflector.findField(params.javaClass, "topToBottom")
    private val top = Reflector.findField(params.javaClass, "topToTop")
    private val ids = intArrayOf(introId, commentsId)
    private val padding = mutableMapOf<ViewGroup, Inset>()

    private inner class Inset(val view: ViewGroup) {
        private val clip = view.clipToPadding
        private var initial = view.paddingTop
        private var applied = -1

        fun apply() {
            if (view.paddingTop != applied) {
                initial = view.paddingTop
                applied = initial + headerHeight
                view.setPadding(view.paddingLeft, applied, view.paddingRight, view.paddingBottom)
            }
            if (view.clipToPadding) view.clipToPadding = false
        }

        fun restore() {
            if (view.paddingTop == applied) {
                view.setPadding(view.paddingLeft, initial, view.paddingRight, view.paddingBottom)
            }
            if (clip) view.clipToPadding = true
        }
    }

    fun extend() {
        // Keep the host's anchor when it inserts or resizes a banner above the tabs.
        below.setInt(params, -1)
        top.setInt(params, tabId)
        pager.layoutParams = params
    }

    fun update(): Boolean {
        if (pager.layoutParams !== params || below.getInt(params) != -1 || top.getInt(params) != tabId) return false
        for (key in ids) {
            val list = pager.findViewById<android.view.View>(key) as? ViewGroup ?: continue
            if (list.width != pager.width || list.height < pager.height / 2) continue
            padding.getOrPut(list) { Inset(list) }.apply()
        }
        padding.entries.removeAll { (list, inset) ->
            (!list.isAttachedToWindow).also { detached -> if (detached) inset.restore() }
        }
        return true
    }

    fun restore() {
        padding.values.forEach { it.restore() }
        padding.clear()
        if (pager.layoutParams === params && below.getInt(params) == -1 && top.getInt(params) == tabId) {
            top.setInt(params, -1)
            below.setInt(params, tabId)
            pager.layoutParams = params
        }
    }

    companion object {
        fun bind(pager: ViewGroup, tabs: ViewGroup, introId: Int, commentsId: Int, headerHeight: Int): VideoHeaderViewport? {
            if (introId <= 0 || commentsId <= 0 || pager.layoutParams.height != 0 ||
                tabs.height <= 0 || pager.top != tabs.bottom || pager.height <= 0) return null
            val tabId = tabs.id
            return runCatching {
                VideoHeaderViewport(pager, tabId, introId, commentsId, headerHeight).takeIf {
                    it.below.getInt(it.params) == tabId && it.top.getInt(it.params) == -1
                }
            }.getOrNull()
        }
    }
}
