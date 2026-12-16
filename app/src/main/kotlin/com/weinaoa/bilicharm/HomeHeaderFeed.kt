/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.core.view.isNotEmpty
import androidx.core.view.isEmpty
import androidx.core.view.isVisible
import androidx.core.graphics.withTranslation
import androidx.core.graphics.withClip
import com.weinaoa.bilicharm.hypermodifier.runtime.NativeGpuBackdrop
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.ProgressiveTopBarDefaults as Material

/** Extend the recycler above its refresh container. Its parent still clips at the native
 * touch boundary. Replay only the clipped band behind the entire header. */
@RequiresApi(33)
internal class HomeHeaderFeed(
    private val top: View, private val tabs: View, private val pager: ViewGroup?,
    private val id: (String) -> Int, private val glass: Boolean, private val surface: Int, private val mode: String
) {
    private class Page(val swipe: ViewGroup, val list: ViewGroup, val node: RenderNode, val depth: Int, val compose: HomeComposeFeed.Inset? = null) {
        val padding = list.paddingTop
        val clip = list.clipToPadding
        var start = Int.MIN_VALUE
        var x = Int.MIN_VALUE
        var y = Int.MIN_VALUE

        fun extend() {
            if (compose != null) return compose.extend()
            if (swipe.paddingTop != -depth) swipe.setPadding(swipe.paddingLeft, -depth, swipe.paddingRight, swipe.paddingBottom)
            if (list.paddingTop != padding + depth) {
                val atStart = !list.canScrollVertically(-1)
                list.setPadding(list.paddingLeft, padding + depth, list.paddingRight, list.paddingBottom)
                if (atStart && list.isNotEmpty()) list.scrollBy(0, -depth)
            }
            if (list.clipToPadding) list.clipToPadding = false
        }

        // Some feeds have an opaque recycler background. Only replay the part occupied by cards.
        fun cardStart(): Int {
            compose?.let { return it.start() }
            if (list.isEmpty() || !list.isShown) return depth
            // A nested recycler starts at zero inside its extended parent. Its
            // first card may still be entirely below the visible header.
            var start = depth
            for (i in 0 until list.childCount) {
                val card = list.getChildAt(i)
                if (card.isVisible) start = minOf(start, list.top + card.y.toInt())
                if (start <= -depth) return -depth
            }
            return start
        }

        fun restore() {
            compose?.let { it.release(); return }
            if (swipe.paddingTop == -depth) swipe.setPadding(swipe.paddingLeft, 0, swipe.paddingRight, swipe.paddingBottom)
            if (list.paddingTop == padding + depth) list.setPadding(list.paddingLeft, padding, list.paddingRight, list.paddingBottom)
            list.clipToPadding = clip
        }
    }

    // The page gutter may differ from the card surface used by the window.
    // Use the first opaque background on the active list's own ancestry.
    private fun pageColor(list: View): Int {
        var view: View? = list
        while (view != null) {
            val color = when (val background = view.background) {
                is ColorDrawable -> background.color
                is GradientDrawable -> background.color?.defaultColor
                else -> null
            }
            if (color != null && Color.alpha(color) == 255) return color
            if (view === pager) break
            view = view.parent as? View
        }
        return Color.TRANSPARENT
    }

    var gutter = Color.TRANSPARENT
        private set

    private val pages = mutableMapOf<View, Page>()
    private val origin = IntArray(2)
    private val at = IntArray(2)
    private val band = RenderNode("Home header cards")
    private val visible = RenderNode("Home header transition")
    private val sampleTint = Paint().apply { blendMode = BlendMode.SRC_ATOP }
    private val leadingEdge = Paint().apply { blendMode = BlendMode.DST_IN }
    private var rowHeight = 0
    private var headerHeight = 0
    private var upperOffset = 0
    // Capture past the bottom edge so a moving row never becomes the blur's clamped border.
    private fun configure(height: Int) {
        headerHeight = height
        rowHeight = tabs.height
        val end = height.toFloat()
        fun mask(vararg stops: Pair<Float, Int>): RenderEffect {
            val shader = LinearGradient(0f, 0f, 0f, end * 2,
                IntArray(stops.size) { stops[it].second shl 24 },
                FloatArray(stops.size) { stops[it].first / 2 }, Shader.TileMode.CLAMP)
            return RenderEffect.createShaderEffect(shader)
        }
        val source = RenderEffect.createOffsetEffect(0f, 0f)
        val transition = if (glass) {
            // Keep clock contrast on both native skins and the plain theme surface.
            val rowStart = top.height / end
            val rowMiddle = rowStart + (1f - rowStart) * .55f
            leadingEdge.shader = LinearGradient(0f, 0f, 0f, 1f, Color.TRANSPARENT, Color.BLACK,
                Shader.TileMode.CLAMP)
            val opacity = when (mode) {
                TopBackground.ALL -> mask(0f to 38, rowStart to 72, rowMiddle to 160, 1f to 255)
                TopBackground.OFF -> mask(0f to 72, rowStart to 100, rowMiddle to 148, 1f to 255)
                else -> mask(0f to 28, rowStart to 48, rowMiddle to 135, 1f to 255)
            }
            RenderEffect.createBlendModeEffect(source, opacity, BlendMode.DST_IN)
        } else {
            // Preserve the standalone skin-removal mode without floating controls.
            val radius = Material.BlurRadiusDp * tabs.resources.displayMetrics.density
            val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
            val soft = RenderEffect.createBlendModeEffect(blur,
                mask(0f to 75, Material.BlurFadeStart to 96, 1f to 0), BlendMode.DST_IN)
            // Without a glass pill, keep sharp card text below the channel labels.
            val detail = if (mode == TopBackground.PARTIAL) {
                val labelEnd = 1f - rowHeight * .25f / end
                mask(0f to 48, labelEnd to 32, 1f to 255)
            } else {
                mask(0f to 63, Material.BlurFadeStart to 45, Material.OverlayEndFraction to 64, 1f to 255)
            }
            val sharp = RenderEffect.createBlendModeEffect(source, detail, BlendMode.DST_IN)
            RenderEffect.createBlendModeEffect(soft, sharp, BlendMode.SRC_OVER)
        }
        visible.setRenderEffect(transition)

        // Keep the sampling bleed opaque at its edges; retain card color through
        // the middle of the lens without changing the shared glass recipe.
        val rgb = surface and 0xffffff
        sampleTint.shader = LinearGradient(0f, 0f, 0f, rowHeight * 2f,
            intArrayOf(surface, rgb or (68 shl 24), rgb or (24 shl 24), rgb or (98 shl 24), surface),
            floatArrayOf(0f, .24f, .42f, .68f, 1f), Shader.TileMode.CLAMP)
    }

    private val unsupported = java.util.WeakHashMap<View, Boolean>()
    private var warned = false

    private fun resolve(root: View, depth: Int): Page? {
        if (root !is ViewGroup || root.height <= depth || root.width != pager?.width || root.height != pager.height) return null
        if (root.id == id("rootFL")) {
            val view = root.findViewById<View>(id("cvContainer")) as? ViewGroup ?: return null
            if (view.parent !== root || view.height != root.height || view.width != root.width) return null
            val node = NativeGpuBackdrop.retainedNode(view) ?: return null
            val inset = HomeComposeFeed.bind(view, depth) ?: return null
            return Page(root, view, node, depth, inset)
        }
        val (swipeId, listId) = when {
            root.id == id("liveTabContainer") -> id("refreshLayout") to id("recyclerView")
            root.id == id("refresh") -> root.id to id("list")
            else -> id("swipe_layout") to id("recycler_view")
        }
        if (swipeId == 0 || listId == 0) return null
        val swipe = root.findViewById<View>(swipeId) as? ViewGroup ?: return null
        if (swipe.height != root.height || swipe.width != root.width) return null
        val list = swipe.findViewById<View>(listId) as? ViewGroup ?: return null
        val parent = list.parent as? ViewGroup ?: return null
        if (parent !== swipe && (parent !is android.widget.FrameLayout || parent.parent !== swipe ||
                parent.top != 0 || parent.height != swipe.height)) return null
        if (swipe.paddingTop != 0 || list.top != 0 ||
            list.width != root.width || list.height != swipe.height || swipe.height < depth * 2 ||
            !generateSequence<Class<*>>(list.javaClass) { it.superclass }.any { it.name == "androidx.recyclerview.widget.RecyclerView" }) return null
        val node = NativeGpuBackdrop.retainedNode(list) ?: return null
        return Page(swipe, list, node, depth)
    }

    fun align() {
        if (pager == null || pager.width <= 0 || tabs.width <= 0) return
        tabs.getLocationInWindow(origin)
        val depth = top.height + tabs.height
        if (top.height <= 0 || tabs.height <= 0) return
        // Keep the recycler extent constant. Only the crop moves during a fling.
        origin[1] -= top.height
        top.getLocationInWindow(at)
        val offset = at[1] - origin[1]
        if (upperOffset != offset) {
            upperOffset = offset
            upper.invalidateSelf()
        }
        var changed = headerHeight != depth || rowHeight != tabs.height || band.width != tabs.width || !band.hasDisplayList() || !visible.hasDisplayList()
        if (headerHeight != depth || rowHeight != tabs.height) configure(depth)
        val iterator = pages.iterator()
        while (iterator.hasNext()) {
            val (root, page) = iterator.next()
            if (root.parent !== pager || !page.list.isAttachedToWindow || page.depth != depth) {
                page.restore()
                iterator.remove()
                changed = true
            }
        }
        var background = Color.TRANSPARENT
        for (i in 0 until pager.childCount) {
            val root = pager.getChildAt(i)
            if (unsupported.containsKey(root)) continue
            val page = pages[root] ?: resolve(root, depth)?.also { pages[root] = it } ?: continue
            val inset = page.compose
            if (inset != null && inset.failed) {
                page.restore()
                pages.remove(root)
                unsupported[root] = true
                HookRuntime.log("HOME_COMPOSE_SKIPPED: no verified full-height list")
                changed = true
                continue
            }
            page.extend()
            page.list.getLocationInWindow(at)
            val x = at[0] - origin[0] - page.list.left
            val y = at[1] - origin[1] - page.list.top
            if (mode != TopBackground.OFF && kotlin.math.abs(x) <= tabs.width / 2 && page.list.isShown) {
                background = pageColor(page.list)
            }
            // A texture update can restrict window damage to the video bounds, slicing
            // through the blurred row. Refresh the entire retained band in this same
            // traversal, without scheduling another frame or invalidating the list.
            if (glass && kotlin.math.abs(x) < tabs.width && page.list.isDirty) changed = true
            // Content above the crop cannot affect the clip. Avoid recording a new
            // display list for every pixel once the first card has passed the edge.
            val start = page.cardStart().coerceAtLeast(-y - rowHeight)
            if (page.x != x || page.y != y || page.start != start) {
                page.start = start
                page.x = x
                page.y = y
                changed = true
            }
        }
        gutter = background
        if (!warned && pages.isEmpty() && pager.isNotEmpty()) {
            HookRuntime.log("HOME_HEADER_FEED_UNAVAILABLE: waiting for a supported home list")
            warned = true
        }
        if (!changed) return
        band.setPosition(0, 0, tabs.width, depth + rowHeight)
        val canvas = band.beginRecording()
        try {
            for (page in pages.values) {
                if (page.x <= -tabs.width || page.x >= tabs.width || !page.list.isShown) continue
                canvas.withTranslation(page.x.toFloat(), page.y.toFloat()) {
                    clipRect(0, page.start, tabs.width, band.height)
                    drawRenderNode(page.node)
                }
            }
        } finally { band.endRecording() }
        visible.setPosition(0, 0, tabs.width, depth + rowHeight)
        val output = visible.beginRecording()
        try {
            output.drawRenderNode(band)
            // The existing effect layer isolates DST_IN from the skin. Feather
            // the moving edge per page without changing the lenses' source or
            // leaving a gap where the native list starts.
            if (glass) for (page in pages.values) {
                val edge = page.y + page.start
                if (edge <= -rowHeight || edge >= depth || !page.list.isShown ||
                    page.x <= -tabs.width || page.x >= tabs.width) continue
                val extent = minOf(rowHeight, depth - edge)
                output.withTranslation(page.x.toFloat(), edge.toFloat()) {
                    scale(1f, extent.toFloat())
                    drawRect(0f, 0f, tabs.width.toFloat(), 1f, leadingEdge)
                }
            }
        } finally { visible.endRecording() }
        upper.setBounds(0, 0, top.width, top.height)
        lower.setBounds(0, 0, tabs.width, tabs.height)
        upper.invalidateSelf()
        lower.invalidateSelf()
    }

    fun sample(canvas: Canvas) {
        if (!canvas.isHardwareAccelerated || !band.hasDisplayList()) return
        canvas.withClip(0, 0, band.width, rowHeight * 2) {
            withTranslation(0f, -top.height.toFloat()) { drawRenderNode(band) }
            drawRect(0f, 0f, band.width.toFloat(), rowHeight * 2f, sampleTint)
        }
    }

    private inner class Slice(val isTop: Boolean) : Drawable() {
        override fun draw(canvas: Canvas) {
            if (canvas.isHardwareAccelerated && visible.hasDisplayList()) {
                val offset = if (isTop) upperOffset else top.height
                canvas.withClip(bounds) {
                    withTranslation(0f, -offset.toFloat()) { drawRenderNode(visible) }
                }
            }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private val upper = Slice(true)
    private val lower = Slice(false)

    fun sampleUpper(canvas: Canvas) = upper.draw(canvas)
    fun setVisible(visible: Boolean) {
        if (visible) {
            top.overlay.add(upper)
            tabs.overlay.add(lower)
        } else {
            top.overlay.remove(upper)
            tabs.overlay.remove(lower)
        }
    }

    fun detach() {
        pages.values.forEach { it.restore() }
        pages.clear()
        visible.discardDisplayList()
        band.discardDisplayList()
    }
}
