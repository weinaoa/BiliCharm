/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout

/** 8.95's rank chips are flattened Lynx nodes, absent from the Android view tree. */
internal class LiveMedalRankRow private constructor(
    val row: ViewGroup, val host: RelativeLayout, private val lynx: View,
    private val bounds: () -> Rect,
    val paint: TextPaint, val color: Int, val radius: Float, val padding: Int,
    val height: Int
) {
    fun sameStyle(other: LiveMedalRankRow?): Boolean = other != null &&
        height == other.height && padding == other.padding && color == other.color &&
        radius == other.radius && paint.textSize == other.paint.textSize &&
        paint.color == other.paint.color && paint.typeface == other.paint.typeface &&
        paint.letterSpacing == other.paint.letterSpacing

    fun position(width: Int): Rect? {
        if (!lynx.isShown || lynx.width <= 0 || width <= 0) return null
        val anchor = Rect(bounds())
        val gap = Math.round(4 * row.resources.displayMetrics.density)
        fun Rect.box() = LiveMedalPlacement.Box(left, top, right, bottom)
        val origin = IntArray(2); val parent = IntArray(2)
        lynx.getLocationOnScreen(origin); host.getLocationOnScreen(parent)
        // Time-limited activity cards can cover the right end of the rank row.
        val top = origin[1] + anchor.top
        val bottom = origin[1] + anchor.bottom
        for (name in listOf("top_operation_right_lynx_container", "top_operation_right_list_view")) {
            val id = row.resources.externalIdentifier(name, "id", row.context.packageName)
            val card = row.rootView.findViewById<View>(id) ?: continue
            val visible = Rect()
            if (card.isShown && card.getGlobalVisibleRect(visible) && visible.top < bottom && visible.bottom > top) {
                anchor.left = minOf(anchor.left, visible.left - origin[0])
            }
        }
        val result = LiveMedalPlacement.beforeMore(anchor.box(), 0, width, gap) ?: return null
        if (gap < 0 || anchor.height() != height) return null
        return Rect(result.left + origin[0] - parent[0], result.top + origin[1] - parent[1],
            result.right + origin[0] - parent[0], result.bottom + origin[1] - parent[1])
    }

    companion object {
        private fun call(node: Any, name: String): Any? = node.javaClass.getMethod(name).invoke(node)
        private var lynxBindings: LynxRankBindings? = null

        fun bind(dex: HostDex) {
            lynxBindings = runCatching { LynxRankBindings(dex) }
                .onSuccess { HookRuntime.log("LIVE_MEDAL_RANK_LYNX_READY") }
                .onFailure { HookRuntime.log("LIVE_MEDAL_RANK_LYNX_UNSUPPORTED: $it") }.getOrNull()
        }

        private fun children(node: Any) = (call(node, "getChildren") as? List<*>)?.filterNotNull().orEmpty()
        private fun label(lynx: LynxRankBindings, node: Any, text: String): Any? {
            if (lynx.label(node) == text) return node
            return children(node).firstNotNullOfOrNull { label(lynx, it, text) }
        }
        private fun nativeBackground(lynx: LynxRankBindings, node: Any): Drawable? {
            lynx.nativeBackground(node)?.let { return it }
            return children(node).firstNotNullOfOrNull { nativeBackground(lynx, it) }
        }
        private fun lynx(view: View): View? {
            if (view.javaClass.name == "com.lynx.tasm.LynxView") return view
            return (view as? ViewGroup)?.let { group ->
                (0 until group.childCount).firstNotNullOfOrNull { lynx(group.getChildAt(it)) }
            }
        }
        private class Sample(val color: Int, val at: Long)
        private val samples = java.util.WeakHashMap<View, Sample>()
        private val pixel by lazy { android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888) }

        // Some Lynx pills are flattened: their fill is painted by the LynxView itself.
        // Draw the live chip onto transparent ARGB to retain the host's source alpha.
        private fun surface(root: ViewGroup, row: ViewGroup, chip: View?): Int {
            val toolbarId = root.resources.externalIdentifier("fl_rank_lynx", "id", root.context.packageName)
            val toolbar = root.findViewById<View>(toolbarId)?.let { lynx(it) as? ViewGroup }
            val headerChip = toolbar?.let { bar ->
                (0 until bar.childCount).map { bar.getChildAt(it) }.filter {
                    it.isShown && it.left > bar.width / 2 && it.width > it.height && it.height > 0
                }.maxByOrNull { it.width }
            }
            fun sample(parent: ViewGroup, anchor: View): Int? {
                val time = android.os.SystemClock.uptimeMillis()
                samples[anchor]?.takeIf { time - it.at < 1000 }?.let { return it.color }
                val x = anchor.left + (anchor.height / 10).coerceAtLeast(1)
                val y = anchor.top + anchor.height / 2
                pixel.eraseColor(android.graphics.Color.TRANSPARENT)
                val canvas = android.graphics.Canvas(pixel)
                canvas.translate(-x.toFloat(), -y.toFloat())
                val color = runCatching { parent.draw(canvas); pixel.getPixel(0, 0) }.getOrNull()
                if (color == null || android.graphics.Color.alpha(color) == 0) return null
                samples[anchor] = Sample(color, time)
                return color
            }
            return chip?.let { sample(row, it) }
                ?: headerChip?.let { sample(toolbar, it) }
                ?: android.graphics.Color.TRANSPARENT
        }

        fun find(root: ViewGroup): LiveMedalRankRow? {
            fun area(name: String): ViewGroup? {
                val id = root.resources.externalIdentifier(name, "id", root.context.packageName)
                return (root.findViewById<View>(id) as? ViewGroup)?.takeIf { it.isShown && it.height > 0 }
            }
            // The fullscreen controller keeps the windowed header attached but hidden.
            val windowRow = area("ll_lynx_top_left_second_line")
            val row = windowRow ?: area("ll_left_area")?.takeIf {
                it.parent === area("rl_widget") && it.childCount == 1
            } ?: return null
            val host = row.parent as? RelativeLayout ?: return null
            val view = lynx(row) as? ViewGroup ?: return null
            val density = row.resources.displayMetrics.density
            val chip = view.getChildAt(0)
            val anchor = when {
                view.childCount == 1 && chip.isShown && chip.width in 1 until view.width / 2 &&
                    chip.right == view.width && chip.height > 0 && chip.top >= 0 && chip.bottom <= view.height ->
                    Rect(chip.left, chip.top, chip.right, chip.bottom)
                view.childCount == 0 && view.width > 0 && view.height > 0 -> {
                    findFlattened(row, host, view)?.let { return it }
                    if (windowRow == null) return null // No confirmed fullscreen anchor.
                    val inset = density.toInt().coerceAtMost(view.height / 4)
                    Rect(view.width, inset, view.width + 1, view.height - inset)
                }
                else -> null
            }
            if (anchor != null) {
                val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 12f * density
                    color = android.graphics.Color.WHITE
                }
                return LiveMedalRankRow(row, host, view, { anchor }, paint,
                    surface(root, view, chip), anchor.height() / 2f, (7 * density).toInt(), anchor.height())
            }
            return findFlattened(row, host, view)
        }

        private fun findFlattened(row: ViewGroup, host: RelativeLayout, view: View): LiveMedalRankRow? = runCatching {
            val lynx = lynxBindings ?: return null
            val ui = call(view, "getLynxUIRoot") ?: return null
            val text = label(lynx, ui, "更多直播") ?: label(lynx, ui, "更多帮玩") ?: return null
            // Anchor the complete right-side chip, including its arrow and background.
            val caption = lynx.label(text) ?: return null
            val chip = children(ui).firstOrNull { label(lynx, it, caption) === text }
                ?: return null
            val anchor = lynx.bounds(chip)
            if (anchor.width() <= 0 || anchor.height() <= 0 || anchor.bottom > row.height) return null
            val layout = lynx.layout(text) ?: return null
            val (drawable, color) = lynx.background(chip, nativeBackground(lynx, chip)) ?: return null
            val outline = Outline().also { drawable.getOutline(it) }
            // Text under the chip's native UIView is relative to that view, unlike flattened ranks.
            val textLeft = lynx.bounds(text).left
            val padding = (if (textLeft >= anchor.left) textLeft - anchor.left else textLeft)
                .coerceIn(0, anchor.width() / 2)
            LiveMedalRankRow(row, host, view, { lynx.bounds(chip) },
                TextPaint(layout.paint), color, outline.radius.takeIf { it > 0F } ?: anchor.height() / 2F,
                padding, anchor.height())
        }.getOrNull()
    }
}
