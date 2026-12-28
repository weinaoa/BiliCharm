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
    private val bounds: () -> Rect, private val moreHidden: Boolean,
    val paint: TextPaint, val color: Int, val radius: Float, val padding: Int,
    val height: Int, private val leftLimit: Int, private val confirmed: Boolean = true
) {
    fun sameStyle(other: LiveMedalRankRow?): Boolean = other != null &&
        height == other.height && padding == other.padding && color == other.color &&
        radius == other.radius && paint.textSize == other.paint.textSize &&
        paint.color == other.paint.color && paint.typeface == other.paint.typeface &&
        paint.letterSpacing == other.paint.letterSpacing

    fun positions(medalWidth: Int, scWidth: Int): LiveMedalPlacement.Slots? {
        if (!lynx.isShown || lynx.width <= 0) return null
        val anchor = bounds()
        val gap = Math.round(4 * row.resources.displayMetrics.density)
        fun Rect.box() = LiveMedalPlacement.Box(left, top, right, bottom)
        val origin = IntArray(2); val parent = IntArray(2)
        lynx.getLocationOnScreen(origin); host.getLocationOnScreen(parent)
        // Time-limited activity cards can cover the right end of the rank row.
        val top = origin[1] + anchor.top
        val bottom = origin[1] + anchor.bottom
        var rightLimit = lynx.width
        for (name in listOf("top_operation_right_lynx_container", "top_operation_right_list_view")) {
            val id = row.resources.externalIdentifier(name, "id", row.context.packageName)
            val card = row.rootView.findViewById<View>(id) ?: continue
            val visible = Rect()
            if (card.isShown && card.alpha > 0f && card.getGlobalVisibleRect(visible) &&
                visible.top < bottom && visible.bottom > top) {
                rightLimit = minOf(rightLimit, visible.left - origin[0])
            }
        }
        if (anchor.height() != height) return null
        // Don't display SC against the provisional right edge before Lynx publishes the row.
        val slots = LiveMedalPlacement.slots(anchor.box(), leftLimit, rightLimit, gap, moreHidden,
            medalWidth, if (confirmed) scWidth else 0)
        val dx = origin[0] - parent[0]
        val dy = origin[1] - parent[1]
        return LiveMedalPlacement.Slots(slots.medal?.offset(dx, dy), slots.sc?.offset(dx, dy))
    }

    companion object {
        private fun call(node: Any, name: String): Any? = node.javaClass.getMethod(name).invoke(node)
        var lynxBindings: LynxRankBindings? = null
            private set

        fun bind(dex: HostDex) {
            lynxBindings = runCatching { LynxRankBindings(dex) }
                .onSuccess { HookRuntime.log("LIVE_MEDAL_RANK_LYNX_READY") }
                .onFailure { HookRuntime.log("LIVE_MEDAL_RANK_LYNX_UNSUPPORTED: $it") }.getOrNull()
        }

        private fun children(node: Any) = (call(node, "getChildren") as? List<*>)?.filterNotNull().orEmpty()

        // Ranks can be flattened even when the right-hand shortcut has a native view.
        private fun occupied(view: View, anchor: Rect, density: Float): Int {
            val binding = lynxBindings ?: return 0
            val root = call(view, "getLynxUIRoot") ?: return 0
            // The left flex container stretches all the way to "More". Only its actual
            // rank chips and visible text occupy space, never the container's empty tail.
            fun edge(node: Any): Int {
                val box = binding.bounds(node)
                val native = binding.nativeView(node)
                if (box.left >= anchor.left || box.isEmpty || box.bottom <= anchor.top ||
                    box.top >= anchor.bottom || native?.alpha == 0f ||
                    call(node, "getAlpha") == 0f) return 0
                // Native groups like the camera picker draw their children in local coordinates.
                if (native?.parent === view && native.isShown && box.right <= anchor.left)
                    return Math.round(native.x + native.width)
                val entry = LiveComponent.header(2, binding.label(node))
                if (entry == LiveComponent.HOT || entry == LiveComponent.POPULAR ||
                    binding.layout(node) != null) return box.right
                return children(node).maxOfOrNull(::edge) ?: 0
            }
            val end = children(root).maxOfOrNull(::edge) ?: 0
            return if (end > 0) end + Math.round(4 * density) else 0
        }
        private fun label(lynx: LynxRankBindings, node: Any, text: String): Any? {
            if (lynx.label(node) == text) return node
            return children(node).firstNotNullOfOrNull { label(lynx, it, text) }
        }
        private fun nativeBackground(lynx: LynxRankBindings, node: Any): Drawable? {
            lynx.nativeBackground(node)?.let { return it }
            return children(node).firstNotNullOfOrNull { nativeBackground(lynx, it) }
        }
        // In a mixed fullscreen row the top-level chip can be an unmasked layout
        // wrapper. Check the path to this caption, excluding unrelated siblings.
        private fun captionHidden(lynx: LynxRankBindings, node: Any, text: Any): Boolean? {
            if (node !== text) {
                val hidden = children(node).firstNotNullOfOrNull { captionHidden(lynx, it, text) } ?: return null
                if (hidden) return true
            }
            return lynx.nativeView(node)?.alpha == 0f || runCatching { call(node, "getAlpha") }.getOrNull() == 0f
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

        // Draw the chip itself. Its parent applies the visibility mask when compositing
        // children, so drawing the parent would lose the fill of a hidden shortcut.
        private fun surface(chip: View): Int {
            val time = android.os.SystemClock.uptimeMillis()
            samples[chip]?.takeIf { time - it.at < 1000 }?.let { return it.color }
            pixel.eraseColor(android.graphics.Color.TRANSPARENT)
            val canvas = android.graphics.Canvas(pixel)
            canvas.translate(-(chip.height / 10).coerceAtLeast(1).toFloat(), -(chip.height / 2).toFloat())
            val color = runCatching { chip.draw(canvas); pixel.getPixel(0, 0) }.getOrNull()
                ?.takeIf { android.graphics.Color.alpha(it) > 0 } ?: DEFAULT_FILL
            samples[chip] = Sample(color, time)
            return color
        }

        private const val DEFAULT_FILL = 0x66000000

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
                return LiveMedalRankRow(row, host, view, { anchor }, chip?.alpha == 0f, paint,
                    chip?.let(::surface) ?: DEFAULT_FILL, anchor.height() / 2f, (7 * density).toInt(), anchor.height(),
                    occupied(view, anchor, density), confirmed = chip != null)
            }
            return findFlattened(row, host, view)
        }

        private fun findFlattened(row: ViewGroup, host: RelativeLayout, view: View): LiveMedalRankRow? = runCatching {
            val lynx = lynxBindings ?: return null
            val ui = call(view, "getLynxUIRoot") ?: return null
            val text = label(lynx, ui, "更多直播") ?: label(lynx, ui, "更多帮玩")
                ?: label(lynx, ui, "更多陪玩") ?: return null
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
            LiveMedalRankRow(row, host, view, { lynx.bounds(chip) }, captionHidden(lynx, chip, text) == true,
                TextPaint(layout.paint), color.takeIf { android.graphics.Color.alpha(it) > 0 } ?: DEFAULT_FILL,
                outline.radius.takeIf { it > 0F } ?: anchor.height() / 2F,
                padding, anchor.height(), occupied(view, anchor, row.resources.displayMetrics.density))
        }.getOrNull()
    }
}
