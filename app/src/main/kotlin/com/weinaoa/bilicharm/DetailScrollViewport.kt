// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/** Keep the scroll body full-height and reserve enough space for its last item. */
internal class DetailScrollViewport(activity: Activity, private val bar: ViewGroup, private val decor: View) {
    private fun Activity.hostId(name: String) = resources.externalIdentifier(name, "id", packageName)

    private val containers = listOf("opus_nested_scroll", "comment_main", "cmt3_swipe_refresh")
        .map { activity.hostId(it) }.filter { it > 0 }.toSet()
    private val commentList = activity.hostId("cmt3_recycler")
    private val constraints = IdentityHashMap<View, AnchorChange>()
    private val scrollPads = IdentityHashMap<ViewGroup, ScrollTail>()
    private val screen = IntArray(2)

    fun apply(barTop: Int? = null, reserveAcrossPage: Boolean = false) {
        val parent = bar.parent as? ViewGroup
        val observed = (0 until (parent?.childCount ?: 0)).mapNotNull { parent?.getChildAt(it) }
            .filter { it.id in containers }
        constraints.entries.removeIf { (child, binding) ->
            if (child in observed && child.layoutParams === binding.params) false
            else {
                binding.release()
                true
            }
        }
        for (child in observed) {
            val change = constraints[child] ?: AnchorChange.bind(child, bar.id)?.also { constraints[child] = it }
            change?.extend()
        }
        if (commentList == 0) return

        bar.getLocationOnScreen(screen)
        val boundary = barTop ?: (screen[1] - DetailBottomBarHook.translation(bar).roundToInt())
        val page = if (reserveAcrossPage) decor else parent ?: decor
        val found = linkedSetOf<ViewGroup>()
        val pending = ArrayDeque<View>()
        pending.add(page)
        while (pending.isNotEmpty()) {
            val group = pending.removeLast() as? ViewGroup ?: continue
            if (!group.isShown) continue
            if (group.id == commentList) found += group
            for (index in 0 until group.childCount) pending.add(group.getChildAt(index))
        }
        scrollPads.entries.removeIf { (list, tail) ->
            if (list in found) false else {
                tail.release()
                true
            }
        }
        for (list in found) {
            list.getLocationOnScreen(screen)
            val covered = screen[1] + list.height - boundary
            scrollPads.getOrPut(list) { ScrollTail(list) }.extend(covered.coerceAtLeast(0))
        }
    }

    fun restore() {
        constraints.values.forEach(AnchorChange::release)
        scrollPads.values.forEach(ScrollTail::release)
        constraints.clear()
        scrollPads.clear()
    }

    private data class Rules(val bottomToBar: Int, val bottomToParent: Int)

    private class AnchorChange(
        private val view: View,
        val params: ViewGroup.LayoutParams,
        private val read: () -> Rules,
        private val write: (Rules) -> Unit,
        private val original: Rules,
        private val extended: Rules
    ) {
        private var applied = false

        fun extend() {
            if (replace(original, extended)) applied = true
        }

        fun release() {
            if (applied) replace(extended, original)
            applied = false
        }

        private fun replace(from: Rules, to: Rules): Boolean {
            if (view.layoutParams !== params) return false
            return try {
                if (read() != from) false
                else {
                    write(to)
                    view.layoutParams = params
                    true
                }
            } catch (_: ReflectiveOperationException) {
                false
            }
        }

        companion object {
            fun bind(view: View, barId: Int): AnchorChange? {
                if (barId <= 0) return null
                val params = view.layoutParams ?: return null
                return try {
                    if (params is RelativeLayout.LayoutParams) {
                        val rules = { Rules(params.getRule(RelativeLayout.ABOVE), params.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM)) }
                        val baseline = rules().takeIf { it.bottomToBar == barId } ?: return null
                        AnchorChange(view, params, rules, { pair ->
                            params.addRule(RelativeLayout.ABOVE, pair.bottomToBar)
                            params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM, pair.bottomToParent)
                        }, baseline, Rules(0, RelativeLayout.TRUE))
                    } else {
                        val above = Reflector.findField(params.javaClass, "bottomToTop")
                        val parent = Reflector.findField(params.javaClass, "bottomToBottom")
                        val rules = { Rules(above.getInt(params), parent.getInt(params)) }
                        val baseline = rules().takeIf { it.bottomToBar == barId } ?: return null
                        AnchorChange(view, params, rules, { pair ->
                            above.setInt(params, pair.bottomToBar)
                            parent.setInt(params, pair.bottomToParent)
                        }, baseline, Rules(-1, 0))
                    }
                } catch (_: ReflectiveOperationException) {
                    null
                }
            }
        }
    }

    private class ScrollTail(private val list: ViewGroup) {
        private val padding = BottomSheetInsetState()
        private val originallyClipped = list.clipToPadding

        fun extend(pixels: Int) {
            assign(padding.apply(list.paddingBottom, pixels))
            if (list.clipToPadding) list.clipToPadding = false
        }

        fun release() {
            assign(padding.restore(list.paddingBottom))
            if (originallyClipped && !list.clipToPadding) list.clipToPadding = true
        }

        private fun assign(bottom: Int) {
            if (list.paddingBottom != bottom) list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, bottom)
        }
    }
}
