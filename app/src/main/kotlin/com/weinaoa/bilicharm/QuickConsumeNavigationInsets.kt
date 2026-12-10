/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import java.util.IdentityHashMap

/** Let each quick-consume page scroll behind navigation; keep its final item safe. */
internal class QuickConsumeNavigationInsets {
    private class ListInset(val view: ViewGroup) {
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

    fun apply(content: View, inset: Int): Boolean {
        val pagerId = content.resources.externalIdentifier("dy_pager", "id", content.context.packageName)
        val pager = if (pagerId == 0) null else content.findViewById<ViewGroup>(pagerId)
        val present = java.util.Collections.newSetFromMap(IdentityHashMap<ViewGroup, Boolean>())
        var changed = false
        fun visit(view: View) {
            if (view !is ViewGroup) return
            if (view.javaClass.name == "androidx.recyclerview.widget.RecyclerView" && view.isLaidOut) {
                present.add(view)
                view.getLocationInWindow(position)
                // Native pages can extend below the window. Include that overshoot
                // so a final action still scrolls entirely above the gesture area.
                val safe = (position[1] + view.height - (content.rootView.height - inset)).coerceAtLeast(0)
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
