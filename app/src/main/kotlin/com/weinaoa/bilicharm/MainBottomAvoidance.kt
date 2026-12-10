// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import java.util.IdentityHashMap
import kotlin.math.roundToInt

internal class MainBottomAvoidance {
    private class Adjustment(var original: Int, var written: Int = original) {
        val consumed: Int get() = original - written
        fun update(current: Int) {
            if (current != written) {
                original = current
                written = current
            }
        }
    }

    private class Edges(view: View) {
        val padding = Adjustment(view.paddingBottom)
        val margin = Adjustment((view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
    }

    private val saved = IdentityHashMap<View, Edges>()

    fun apply(bar: View, content: View, windowBottom: Int, inset: Int): Boolean {
        if (!bar.isShown || bar.height <= 0) return false
        val chain = generateSequence(bar) { it.parent as? View }.takeWhile { it !== content }.toList()
        if (chain.lastOrNull()?.parent !== content && bar !== content) return false
        val path = chain + content
        // Sample the gap only after the entire path has settled at its layout position.
        if (path.any { view ->
            val offset = view.translationY
            view.isLayoutRequested || !offset.isFinite() || offset.roundToInt() != 0
        }) return false
        var spent = 0
        for (view in path) {
            val edges = saved[view] ?: continue
            edges.padding.update(view.paddingBottom)
            edges.margin.update((view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
            spent += edges.padding.consumed + edges.margin.consumed
        }

        val position = IntArray(2)
        bar.getLocationInWindow(position)
        val available = MainBottomGeometry.consume(inset - spent, windowBottom - position[1] - bar.height)
        if (available == 0) return false
        for (view in path) {
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            val padding = if (view === bar) 0 else MainBottomGeometry.consume(view.paddingBottom, available)
            val margin = MainBottomGeometry.consume(params?.bottomMargin ?: 0, available - padding)
            if (padding == 0 && margin == 0) continue
            val edges = saved.getOrPut(view) { Edges(view) }
            if (padding != 0) {
                edges.padding.written -= padding
                writePadding(view, edges.padding.written)
            }
            if (margin != 0 && params != null) {
                edges.margin.written -= margin
                params.bottomMargin = edges.margin.written
                view.layoutParams = params
            }
            // Resample the physical gap after Android lays out this change.
            return true
        }
        return false
    }

    fun report(bar: View, root: View, windowBottom: Int, inset: Int) {
        val xy = IntArray(2)
        val sample = buildString {
            append("MAIN_NAV_COMPOSE inset=").append(inset).append(" window=").append(windowBottom)
            var item: View? = bar
            while (item != null) {
                val view = item
                view.getLocationInWindow(xy)
                append(" [").append(view.javaClass.simpleName)
                append(" y=").append(xy[1]).append(" height=").append(view.height)
                append(" padding=").append(view.paddingBottom)
                (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let { append(" margin=").append(it.bottomMargin) }
                saved[view]?.let {
                    append(" consumed=").append(it.padding.consumed + it.margin.consumed)
                }
                append(']')
                item = if (view === root) null else view.parent as? View
            }
        }
        CompatibilityDiagnostics.record(sample)
    }

    fun restore() {
        for ((view, edges) in saved) {
            if (edges.padding.consumed != 0 && view.paddingBottom == edges.padding.written) {
                writePadding(view, edges.padding.original)
            }
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (edges.margin.consumed != 0 && params?.bottomMargin == edges.margin.written) {
                params.bottomMargin = edges.margin.original
                view.layoutParams = params
            }
        }
        saved.clear()
    }

    private fun writePadding(view: View, bottom: Int) {
        view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bottom)
    }
}
