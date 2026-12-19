/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import java.util.IdentityHashMap

/** Let each pager list scroll behind navigation; keep its final item safe. */
internal class PagerNavigationInsets {
    internal class ListInset(val view: ViewGroup) {
        val state = DetailInsetState()
        val clip = view.clipToPadding

        fun apply(inset: Int): Boolean {
            state.apply(view.paddingBottom, view.layoutParams.height, view.height, inset, false)
            val changed = view.paddingBottom != state.lastPadding || view.clipToPadding
            if (view.paddingBottom != state.lastPadding) {
                view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, state.lastPadding)
            }
            view.clipToPadding = false
            return changed
        }

        fun restore() {
            if (view.paddingBottom == state.lastPadding) {
                view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, state.padding)
            }
            view.clipToPadding = clip
            state.restored()
        }
    }

    private val lists = IdentityHashMap<ViewGroup, ListInset>()
    private val position = IntArray(2)

    fun applyQuickConsume(content: View, inset: Int): Boolean {
        val pagerId = content.resources.externalIdentifier("dy_pager", "id", content.context.packageName)
        val pager = if (pagerId == 0) null else content.findViewById<ViewGroup>(pagerId)
        return applyLists(content, pager, inset)
    }

    private fun searchPager(content: View): ViewGroup? {
        fun child(parent: View, name: String): ViewGroup? {
            val id = parent.resources.externalIdentifier(name, "id", parent.context.packageName)
            return if (id == 0) null else parent.findViewById<View>(id) as? ViewGroup
        }
        val results = child(content, "search_result_layout") ?: return null
        return child(results, "pager")?.takeIf { it.isShown && it.isLaidOut }
    }

    // Null keeps the ordinary page inset for discovery, suggestions and unknown layouts.
    fun applySearch(content: View, inset: Int): Boolean? {
        val pager = searchPager(content)
        val id = content.resources.externalIdentifier("recycler_view", "id", content.context.packageName)
        if (pager == null || id == 0) {
            restore()
            return null
        }
        return applyLists(content, pager, inset, id).takeIf { lists.isNotEmpty() }
    }

    private fun applyLists(content: View, pager: ViewGroup?, inset: Int, searchListId: Int? = null): Boolean {
        val present = java.util.Collections.newSetFromMap(IdentityHashMap<ViewGroup, Boolean>())
        var changed = false
        fun visit(view: View) {
            if (view !is ViewGroup) return
            if (searchListId != null && view.visibility != View.VISIBLE) return
            if (view.javaClass.name == "androidx.recyclerview.widget.RecyclerView" && view.isLaidOut) {
                if (searchListId != null && view.id != searchListId) return
                present.add(view)
                val safe = if (searchListId != null) {
                    // The search app bar collapses during scroll, so its offset is transient.
                    inset
                } else {
                    // Quick-consume pages can extend below the window even at the end.
                    view.getLocationInWindow(position)
                    (position[1] + view.height - (content.rootView.height - inset)).coerceAtLeast(0)
                }
                changed = lists.getOrPut(view) { ListInset(view) }.apply(safe) || changed
            } else {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        pager?.let(::visit)
        val iterator = lists.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in present) { entry.value.restore(); iterator.remove() }
        }
        return changed
    }

    fun restore() {
        lists.values.forEach { it.restore() }
        lists.clear()
    }
}
