// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import java.util.WeakHashMap

/** Close only gaps belonging to masked ranks in the fullscreen camera selector's own row. */
internal class LiveMultiview {
    private data class Move(val original: Int, val applied: Int, val pass: Int)
    private val translations = WeakHashMap<View, Move>()
    private val flattened = WeakHashMap<Any, Move>()
    private var failed = false

    fun apply(a: LiveHeader.Access, root: View, nodes: List<Any>, config: Config, pass: Int) {
        if (failed) return
        try {
            val b = a.binding
            for (group in nodes) {
                val children = a.children(group)
                val camera = children.singleOrNull { node ->
                    b.nativeView(node)?.parent === root && a.children(node).any {
                        b.label(it) == "second-line-multiview-more-button" ||
                            b.label(it)?.startsWith("second-line-multiview-item-") == true ||
                            a.children(it).any { child -> b.label(child)?.startsWith("second-line-multiview-item-") == true }
                    }
                } ?: continue
                val view = b.nativeView(camera) ?: continue
                val box = b.bounds(camera)
                if (box.isEmpty || box.left != view.left || box.width() != view.width ||
                    !b.bounds(group).contains(box) || !view.isShown) continue
                if (view.translationX != 0f && view.translationX != translations[view]?.applied?.toFloat()) continue
                val ranks = children.takeWhile { it !== camera }
                if (ranks.size !in 1..2) continue
                val types = ranks.map { LiveComponent.header(2, b.label(it)) }
                if (types.distinct().size != ranks.size ||
                    types.any { it != LiveComponent.HOT && it != LiveComponent.POPULAR }) continue
                val position = b.rankPosition
                val groupLeft = b.bounds(group).left
                val boxes = ranks.map { node ->
                    val rect = b.bounds(node)
                    if (position != null) {
                        val x = position.left(node)
                        val old = flattened[node]?.takeIf { it.applied == x }
                        rect.offsetTo(groupLeft + (old?.original ?: x), rect.top)
                    }
                    rect
                }
                if (boxes.any { it.top != box.top || it.bottom != box.bottom || it.isEmpty }) continue
                val hidden = types.map { it?.hidden(config) == true }
                val shifts = LiveMedalPlacement.rankShifts(boxes.map { it.left until it.right }, hidden, box.left)
                    ?: continue
                // The flattened subtree is laid out from its local origin, including its
                // caption. Passing a drawing coordinate here would add the group inset twice.
                if (shifts.rank != 0) {
                    val chip = ranks.last()
                    if (position == null || b.nativeView(chip) != null) continue
                    val original = boxes.last().left - groupLeft
                    val target = original + shifts.rank
                    if (target < 0) continue
                    flattened[chip] = Move(original, target, pass)
                    if (position.left(chip) != target) position.move(chip, target)
                }
                // Lynx hit testing reads the native view matrix, including translationX.
                translations[view] = Move(0, shifts.camera, pass)
                view.translationX = shifts.camera.toFloat()
            }
        } catch (error: Exception) {
            failed = true
            release(a, null)
            HookRuntime.log("LIVE_MULTIVIEW_UNSUPPORTED: ${error.javaClass.simpleName}")
        }
    }

    fun release(a: LiveHeader.Access, pass: Int?) {
        // A pager or a configuration change can rebind a node before it is released.
        translations.entries.removeAll { (view, change) ->
            if (change.pass == pass) return@removeAll false
            if (view.translationX == change.applied.toFloat()) view.translationX = 0f
            true
        }
        flattened.entries.removeAll { (node, change) ->
            if (change.pass == pass) return@removeAll false
            runCatching {
                val position = a.binding.rankPosition
                if (position != null && position.left(node) == change.applied) position.move(node, change.original)
            }.onFailure { HookRuntime.log("LIVE_MULTIVIEW_RESTORE_FAILED: $it") }
            true
        }
    }
}
