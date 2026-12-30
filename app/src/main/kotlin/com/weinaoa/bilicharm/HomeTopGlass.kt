/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt
import androidx.annotation.RequiresApi
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationGlassParameters

/** Home controls outlive the optional artwork behind each row. */
@RequiresApi(33)
internal class HomeTopGlass(private val activity: Activity) {
    private val ids = mutableMapOf<String, Int>()
    private fun id(name: String) = ids.getOrPut(name) {
        activity.resources.externalIdentifier(name, "id", activity.packageName)
    }

    private fun ViewGroup.uniqueChild(name: String): View? {
        val target = id(name)
        if (target == 0) return null
        var found: View? = null
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.id != target) continue
            if (found != null) return null
            found = child
        }
        return found
    }

    private data class Plane(val container: FrameLayout, val image: ImageView?)

    private fun FrameLayout.plane(name: String): Plane? {
        val target = id(name)
        var matches = 0
        var image: ImageView? = null
        if (target != 0) for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.id != target) continue
            image = child as? ImageView ?: return null
            matches++
        }
        return when (HomeHeaderLayer.resolve(matches, image?.visibility == View.VISIBLE,
            width, height, image?.width ?: 0, image?.height ?: 0)) {
            HomeHeaderLayer.PLAIN -> Plane(this, null)
            HomeHeaderLayer.ARTWORK -> Plane(this, image)
            HomeHeaderLayer.WAIT, HomeHeaderLayer.UNSUPPORTED -> null
        }
    }

    private data class Header(
        val upper: Plane, val lower: Plane, val toolbar: ViewGroup, val title: TextView,
        val avatar: View, val photo: View, val search: View, val actions: List<View>,
        val strip: ViewGroup, val tools: ViewGroup, val category: View, val compactSearch: View,
        val pager: ViewGroup?, val divider: View?
    ) {
        val top get() = upper.container
        val tabs get() = lower.container
    }
    private fun resolve(): Header? {
        val drawer = activity.findViewById<ViewGroup>(id("drawer")) ?: return null
        val content = drawer.uniqueChild("content_layout") as? ViewGroup ?: return null
        val root = content.uniqueChild("coordinatorLayout") as? ViewGroup ?: return null
        val skin = root.uniqueChild("main_top_layout") as? FrameLayout ?: return null
        val top = skin.plane("main_top_bg") ?: return null
        val bar = root.uniqueChild("app_bar") as? ViewGroup ?: return null
        val toolbar = bar.uniqueChild("nav_top_bar") as? ViewGroup ?: return null
        val page = root.uniqueChild("content") as? ViewGroup ?: return null
        val primary = page.uniqueChild("primary_multi_page_layout") as? ViewGroup ?: return null
        val row = primary.uniqueChild("tabs_layout") as? FrameLayout ?: return null
        val tabs = row.plane("tabs_bg_view") ?: return null
        val strip = row.uniqueChild("tabs_shader_container") as? ViewGroup ?: return null
        val title = strip.findViewById<View>(id("tab_title")) as? TextView ?: return null
        val category = row.findViewById<View>(id("category_click_area")) ?: return null
        val tools = category.parent as? ViewGroup ?: return null
        val compact = tools.uniqueChild("search_click_area") ?: return null
        if (tools.parent !== row || tools.childCount != 2 || !category.isClickable || !compact.isClickable ||
            strip.layoutDirection != View.LAYOUT_DIRECTION_LTR) return null
        val nav = toolbar.uniqueChild("navigation") as? ViewGroup ?: return null
        val search = nav.uniqueChild("expand_search") as? ViewGroup ?: return null
        val avatar = nav.uniqueChild("avatar_layout") as? ViewGroup ?: return null
        val photo = avatar.uniqueChild("avatar") ?: return null
        // The menu and its actions use generated IDs. Some skins inflate the badge only on demand.
        val menu = (0 until toolbar.childCount).map { toolbar.getChildAt(it) }
            .singleOrNull { it !== nav && it is ViewGroup && it.isShown } as? ViewGroup ?: return null
        val actions = (0 until menu.childCount).map { menu.getChildAt(it) }.filter { it.isShown }
        if (actions.isEmpty()) return null
        for (action in actions) {
            if (action !is ViewGroup || !action.isClickable) return null
            if (action.findViewById<View>(id("bili_badge_view")) == null &&
                (action.uniqueChild("lottie_icon") !is ImageView || action.uniqueChild("svga_iv") !is ImageView)) return null
        }
        // The plain row can draw a full-width rule over the floating channel shadow.
        val divider = if (tabs.image == null) row.uniqueChild("divider")?.takeIf {
            it !is ViewGroup && !it.isClickable && it.left == 0 && it.right == row.width &&
                it.bottom == row.height && it.height in 1..row.resources.displayMetrics.density.roundToInt()
        } else null
        return Header(top, tabs, toolbar, title, avatar, photo, search, actions, strip, tools, category,
            compact, primary.uniqueChild("pager") as? ViewGroup, divider)
    }

    private class Binding(val view: View, val circle: Boolean, val photo: View?) {
        private val glass = Color.TRANSPARENT.toDrawable()
        private var original = view.background

        // The pager reapplies the native skin during a drag, even before a page settles.
        // Keep the latest native drawable for teardown without resetting the whole toolbar.
        fun ensureGlass() {
            if (view.background === glass) return
            original = view.background
            replace(glass)
        }

        fun restore() {
            if (view.background === glass) replace(original)
        }

        private fun replace(drawable: Drawable?) {
            val left = view.paddingLeft
            val top = view.paddingTop
            val right = view.paddingRight
            val bottom = view.paddingBottom
            view.background = drawable
            if (left != view.paddingLeft || top != view.paddingTop ||
                right != view.paddingRight || bottom != view.paddingBottom) {
                view.setPadding(left, top, right, bottom)
            }
        }
    }

    // One window-space scene, blurred before clipping. Never record a control or its overlay.
    private class Backdrop(val views: Header, val cover: SkinCover) {
        val node = RenderNode("Home skin")
        val origin = IntArray(2)
        private val offset = IntArray(2)
        private var topImage: Drawable? = null
        private var tabImage: Drawable? = null
        private var split = -1
        private var gutter = Color.TRANSPARENT
        private var left = 0
        private val topMatrix = Matrix()
        private val tabMatrix = Matrix()
        fun refresh(): Boolean {
            val top = views.top
            val tabs = views.tabs
            val upper = views.upper.image
            val lower = views.lower.image
            top.getLocationInWindow(origin)
            tabs.getLocationInWindow(offset)
            val x = offset[0] - origin[0]
            val y = offset[1] - origin[1]
            val height = maxOf(top.height, y + tabs.height * 2)
            val background = cover.gutter
            if (node.hasDisplayList() && split == y &&
                gutter == background &&
                node.width == top.width && node.height == height &&
                topImage === upper?.drawable && tabImage === lower?.drawable && left == x &&
                (upper == null || topMatrix == upper.imageMatrix) &&
                (lower == null || tabMatrix == lower.imageMatrix)) return false
            split = y
            gutter = background
            left = x
            upper?.let { topMatrix.set(it.imageMatrix) }
            lower?.let { tabMatrix.set(it.imageMatrix) }
            topImage = upper?.drawable
            tabImage = lower?.drawable
            node.setPosition(0, 0, top.width, height)
            val canvas = node.beginRecording()
            try {
                fun plane(layer: Plane, x: Int, y: Int) {
                    canvas.withTranslation(x.toFloat(), y.toFloat()) {
                        clipRect(0, 0, layer.container.width, layer.container.height)
                        val view = layer.image
                        if (view == null) {
                            drawColor(cover.surface)
                        } else {
                            view.background?.draw(this)
                            withTranslation(view.paddingLeft.toFloat(), view.paddingTop.toFloat()) {
                                concat(view.imageMatrix)
                                view.drawable?.draw(this)
                            }
                        }
                        cover.draw(layer, this)
                    }
                }
                plane(views.upper, 0, 0)
                plane(views.lower, x, y)
                canvas.withTranslation(x.toFloat(), y.toFloat()) {
                    cover.sample(this)
                }
            } finally {
                node.endRecording()
            }
            return true
        }
    }

    private var backdrop: Backdrop? = null
    private val foreground = mutableListOf<View>()
    private var header: Header? = null
    private var recipe: NavigationGlassParameters? = null
    private var dark = false
    private var toolbarSurfaces: HomeGlassSurfaces? = null
    private var channelSurfaces: HomeGlassSurfaces? = null
    private val buttons = mutableListOf<Binding>()
    private val badges by lazy { HomeBadges(id("bili_badge_view")) }
    private var channels: Channels? = null

    /** A bold selection changes the widths of the native wrap-content tabs. Keep labels
     * anchored in row coordinates so the strip can still scroll and animate its indicator.
     * Writing cell widths triggers the host's equal-width layout on the next measure. */
    private class TabSlots(private val surfaces: HomeGlassSurfaces) {
        private class Slot(val cell: ViewGroup, val title: TextView) {
            val text = title.text.toString()
            val originalX = title.translationX
            val anchor = center()
            var appliedX = originalX
            private var tint: Int? = null
            private val background = Binding(cell, false, null)
            private val foreground = cell.foreground?.takeIf { it.isStateful }

            fun prepare() {
                // Keep native hit testing but suppress its rectangular press drawable.
                background.ensureGlass()
                if (foreground != null) cell.foreground = null
            }

            fun restore() {
                color(null)
                if (title.translationX == appliedX) title.translationX = originalX
                background.restore()
                if (foreground != null && cell.foreground == null) cell.foreground = foreground
            }

            // Filter the label separately from the badge and preserve its ColorStateList.
            fun color(value: Int?) {
                if (value == tint) return
                if (tint == null && title.layerType != View.LAYER_TYPE_NONE) return
                if (value == null) {
                    if (title.layerType == View.LAYER_TYPE_HARDWARE) title.setLayerType(View.LAYER_TYPE_NONE, null)
                } else {
                    val paint = Paint().apply { colorFilter = PorterDuffColorFilter(value, PorterDuff.Mode.SRC_IN) }
                    title.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
                }
                tint = value
            }

            fun center() = cell.left + (title.left + title.right) * .5f
        }

        private val slots = mutableListOf<Slot>()
        private var cells = emptyList<IntRange>()
        private var warned = false

        private var normalInk: Int? = null
        private var selectedInk = Color.WHITE
        private var progress = -1f
        private var pageOrigin: Int? = null
        private val tint: (Float) -> Unit = { position ->
            progress = position
            slots.forEachIndexed { index, slot ->
                val coverage = ((.65f - kotlin.math.abs(position - index)) / .3f).coerceIn(0f, 1f)
                val base = normalInk ?: slot.title.textColors.defaultColor
                slot.color(androidx.core.graphics.ColorUtils.blendARGB(base, selectedInk, coverage))
            }
        }

        fun align(first: TextView, accent: Int, normal: Int?, end: Int, pager: ViewGroup?) {
            val row = first.parent?.parent as? LinearLayout ?: return
            if (row.isLayoutRequested) return
            if (slots.size != row.childCount || slots.indices.any { i ->
                    val slot = slots[i]
                    slot.cell !== row.getChildAt(i) || slot.title.parent !== slot.cell ||
                        !slot.text.contentEquals(slot.title.text)
                }) {
                clear()
                if (row.childCount < 2 || row.orientation != LinearLayout.HORIZONTAL) return
                for (i in 0 until row.childCount) {
                    val cell = row.getChildAt(i) as? ViewGroup ?: break
                    val title = cell.findViewById<View>(first.id) as? TextView ?: break
                    if (title.parent !== cell || !cell.isClickable || !cell.isShown || title.width <= 0 ||
                        cell.width < title.width) break
                    slots.add(Slot(cell, title))
                }
                if (slots.size != row.childCount) {
                    clear()
                    if (!warned) HookRuntime.log("HOME_TOP_GLASS_NATIVE_TABS: unsupported tab layout")
                    warned = true
                    return
                }
                slots.forEach { it.prepare() }
                // Match the first label's leading inset on both sides. The glass
                // layer subtracts the same 3dp gap horizontally and vertically.
                val inset = minOf(slots.first().title.left,
                    slots.last().cell.width - slots.last().title.right).coerceAtLeast(0)
                cells = slots.map { slot ->
                    val x = slot.cell.left
                    (x + slot.title.left - inset)..(x + slot.title.right + inset)
                }
            }
            val active = slots.indexOfFirst { it.cell.isSelected || it.title.isSelected }
            val pressed = slots.indexOfFirst { it.cell.isPressed }
            val target = if (pressed >= 0) pressed else active
            // Follow fractional native page offsets during drags. At rest the host
            // selection remains authoritative, including pagers with a different origin.
            val scroll = pager?.takeIf { it.width > 0 && pressed < 0 && active >= 0 }?.let {
                if (it.scrollX % it.width == 0) {
                    // A tap can change active before the first scroll frame.
                    // Keep the origin stable for the lifetime of these tab cells.
                    if (pageOrigin == null) pageOrigin = active - it.scrollX / it.width
                    null
                } else {
                    pageOrigin?.plus(it.scrollX.toFloat() / it.width)
                }
            }?.takeIf { it >= 0f && it <= slots.lastIndex && kotlin.math.abs(it - active) <= 1f }
            selectedInk = if (Color.luminance(accent) > .5f) Color.BLACK else Color.WHITE
            normalInk = normal
            surfaces.selectChannel(cells, target, accent, row, end, scroll, tint)
            tint(if (progress < 0f) active.toFloat() else progress)
            for (slot in slots) {
                val title = slot.title
                val shift = slot.anchor - slot.center()
                if (kotlin.math.abs(shift) > (slot.cell.width - title.width) / 2f) {
                    clear()
                    return
                }
                slot.appliedX = slot.originalX + shift
                if (title.translationX != slot.appliedX) title.translationX = slot.appliedX
            }
        }

        fun clear() {
            slots.forEach { it.restore() }
            slots.clear()
            progress = -1f
            pageOrigin = null
            cells = emptyList()
        }
    }

    /** Preserve the host's own reveal animation and the native hit targets. */
    private class Channels(var views: Header, val surfaces: HomeGlassSurfaces) {
        private val row = views.tabs
        private val slots = TabSlots(surfaces)
        private val artwork = views.lower.image
        private val originalArtworkHeight = artwork?.layoutParams?.height
        private val divider = views.divider?.takeIf { it.alpha == 1f }
        private val originalRowHeight = row.layoutParams.height
        private val stripY = views.strip.translationY
        private val toolsY = views.tools.translationY
        private var appliedStripY = stripY
        private var appliedToolsY = toolsY
        private val targetHeight = (HomeGlassSurfaces.CHANNEL_ROW_DP * row.resources.displayMetrics.density).roundToInt()
        val capsuleHeight = (HomeGlassSurfaces.CAPSULE_HEIGHT_DP * row.resources.displayMetrics.density).roundToInt()

        init {
            if (row.height in 1 until targetHeight) {
                row.layoutParams = row.layoutParams.apply { height = targetHeight }
            }
            // Some versions give the backdrop a fixed height independent of tabs_layout.
            if (artwork != null && artwork.height in 1 until targetHeight) {
                artwork.layoutParams = artwork.layoutParams.apply { height = targetHeight }
            }
            divider?.alpha = 0f
        }
        private val toolbar = views.toolbar
        private val originalLeft = toolbar.paddingLeft
        private val originalRight = toolbar.paddingRight
        private val inset = (14 * row.resources.displayMetrics.density).roundToInt()
        private val at = IntArray(2)
        private val avatarOffset = views.avatar.translationX
        private var avatarShift = 0f
        private var lastLeft = originalLeft
        private var lastRight = originalRight

        fun alignToolbar() {
            val limit = row.width / 6
            if (toolbar.isLayoutRequested || toolbar.width != row.width) return
            val photo = views.photo
            val last = views.actions.last()
            if (photo.width <= 0 || last.width <= 0 || last.height <= 0) return
            row.getLocationInWindow(at)
            val x = at[0]
            photo.getLocationInWindow(at)
            val required = toolbar.paddingLeft + inset - (at[0] - x) + avatarShift.roundToInt()
            val left = required.coerceIn(0, limit)
            // Some host themes already inset the avatar farther than the channel capsule.
            avatarShift = required.coerceIn(-views.avatar.left, 0).toFloat()
            views.avatar.translationX = avatarOffset + avatarShift
            last.getLocationInWindow(at)
            val edge = at[0] - x + last.width / 2f + capsuleHeight / 2f
            val right = (toolbar.paddingRight + edge.roundToInt() - (row.width - inset)).coerceIn(0, limit)
            if (left != toolbar.paddingLeft || right != toolbar.paddingRight) {
                lastLeft = left
                lastRight = right
                toolbar.setPadding(left, toolbar.paddingTop, right, toolbar.paddingBottom)
            }
        }

        private val originalWidth = views.strip.layoutParams.width
        private val originalClip = views.strip.clipBounds
        private val stripClip = Rect()
        private val currentClip = Rect()
        private val stripOffset = views.strip.translationX
        private val toolsOffset = views.tools.translationX
        private var appliedWidth = -1
        private var shift = 0f
        private val indent = inset.toFloat()

        // Transform the whole cell. Moving its ImageView alone clips the left half
        // of the glyph against the cell during the native right-edge reveal.
        private val lens = views.compactSearch
        private val originalLensX = lens.translationX
        private val originalScaleX = lens.scaleX
        private val originalScaleY = lens.scaleY
        private var appliedLensX = originalLensX
        private var appliedScaleX = originalScaleX
        private var appliedScaleY = originalScaleY

        private fun alignLens(progress: Float, reveal: Int) {
            // The host clips the search cell from the right. Center the entire glyph
            // in the revealed part instead of exposing a slice of a full-size icon.
            appliedLensX = originalLensX + (reveal - lens.width) * .5f
            appliedScaleX = originalScaleX * progress
            appliedScaleY = originalScaleY * progress
            if (lens.translationX != appliedLensX) lens.translationX = appliedLensX
            if (lens.scaleX != appliedScaleX) lens.scaleX = appliedScaleX
            if (lens.scaleY != appliedScaleY) lens.scaleY = appliedScaleY
        }

        fun align(accent: Int, normal: Int?) {
            val search = views.compactSearch
            val tools = views.tools
            if (search.width <= 0 || tools.width <= 0 || row.height <= 0) return
            val diameter = minOf(row.height, capsuleHeight)
            val gap = (row.height - diameter) / 2
            // Host interpolation can settle one pixel beyond the hidden endpoint.
            val reveal = (tools.width - search.left).coerceIn(0, search.width)
            val progress = when {
                reveal <= 1 -> 0f
                reveal >= search.width - 1 -> 1f
                else -> reveal.toFloat() / search.width
            }
            // Balance the gap between the toolbar and the first feed card. Return
            // to the native centre as the compact search button is revealed.
            val offsetY = (gap * (1f - progress)).roundToInt()
            val top = gap + offsetY
            appliedStripY = stripY + (row.height - views.strip.height) * .5f - views.strip.top + offsetY
            appliedToolsY = toolsY + (row.height - tools.height) * .5f - tools.top + offsetY
            views.strip.translationY = appliedStripY
            tools.translationY = appliedToolsY
            val right = row.width - inset
            val spacing = (row.height * .18f).toInt()
            val size = (diameter * progress).roundToInt()
            val end = right - size - (spacing * progress).roundToInt()
            surfaces.add(inset, top, end, top + diameter)
            // The search hit box is wider than the lens. Centre them together at full reveal.
            shift = -inset + (reveal - size) * .5f
            alignLens(progress, reveal)
            tools.translationX = toolsOffset + shift
            views.strip.translationX = stripOffset + indent
            // End the scroll range before the menu so the last selected capsule has
            // room for its rounded edge. The host subtracts the revealed search width.
            val textEnd = (tools.left + shift - indent + views.category.width * .42f).roundToInt()
            val width = textEnd + reveal
            val params = views.strip.layoutParams
            if (width > diameter && params.width != width) {
                params.width = width
                views.strip.layoutParams = params
                appliedWidth = width
            }
            // The first pre-draw still has the wider native strip. Wait for our inset
            // before taking anchors, otherwise labels sit off-centre over the indicator.
            if (views.strip.width == width) slots.align(views.title, accent, normal, textEnd + indent.toInt(), views.pager)
            // The host paints its underline in the last few dp of the strip.
            val textBottom = (views.strip.height + views.title.height) / 2 + 1
            stripClip.set(diameter / 4, gap, minOf(width, textEnd), minOf(row.height - gap, textBottom))
            if (originalClip != null && !stripClip.intersect(originalClip)) stripClip.setEmpty()
            if (!views.strip.getClipBounds(currentClip) || currentClip != stripClip) {
                views.strip.clipBounds = stripClip
            }
            if (size > 1) {
                val searchTop = (row.height - size) / 2 + offsetY
                surfaces.add(right - size, searchTop, right, searchTop + size)
            }
        }

        fun clear() {
            slots.clear()
            if (divider?.alpha == 0f) divider.alpha = 1f
            if (artwork != null && originalArtworkHeight != null &&
                artwork.layoutParams.height == targetHeight && originalArtworkHeight != targetHeight) {
                artwork.layoutParams = artwork.layoutParams.apply { height = originalArtworkHeight }
            }
            if (row.layoutParams.height == targetHeight && originalRowHeight != targetHeight) {
                row.layoutParams = row.layoutParams.apply { height = originalRowHeight }
            }
            if (views.strip.translationY == appliedStripY) views.strip.translationY = stripY
            if (views.tools.translationY == appliedToolsY) views.tools.translationY = toolsY
            if (lens.translationX == appliedLensX) lens.translationX = originalLensX
            if (lens.scaleX == appliedScaleX) lens.scaleX = originalScaleX
            if (lens.scaleY == appliedScaleY) lens.scaleY = originalScaleY
            if (views.avatar.translationX == avatarOffset + avatarShift) views.avatar.translationX = avatarOffset
            if (toolbar.paddingLeft == lastLeft && toolbar.paddingRight == lastRight) {
                toolbar.setPadding(originalLeft, toolbar.paddingTop, originalRight, toolbar.paddingBottom)
            }
            if (views.strip.clipBounds == stripClip) views.strip.clipBounds = originalClip
            if (views.strip.translationX == stripOffset + indent) views.strip.translationX = stripOffset
            if (views.tools.translationX == toolsOffset + shift) views.tools.translationX = toolsOffset
            val params = views.strip.layoutParams
            if (appliedWidth > 0 && params.width == appliedWidth) {
                params.width = originalWidth
                views.strip.layoutParams = params
            }
        }
    }

    private var missingSince = 0L
    private var warnedMissing = false
    private var warned = false

    // Erase only the host artwork. The feed is drawn after this drawable, and the
    // glass and native controls are siblings outside the isolated image layer.
    private class SkinEraser(private val image: ImageView, private val mode: String) : Drawable() {
        private val paint = Paint().apply { blendMode = BlendMode.DST_OUT }
        private val backing = Paint().apply { blendMode = BlendMode.DST_OVER }
        private var ownsLayer = false

        fun attach() {
            ownsLayer = image.layerType == View.LAYER_TYPE_NONE
            if (ownsLayer) image.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            image.overlay.add(this)
        }

        fun detach() {
            image.overlay.remove(this)
            if (ownsLayer && image.layerType == View.LAYER_TYPE_HARDWARE) {
                image.setLayerType(View.LAYER_TYPE_NONE, null)
            }
            ownsLayer = false
        }

        fun resize(gutter: Int) {
            if (bounds.right == image.width && bounds.bottom == image.height && backing.color == gutter) return
            backing.color = gutter
            setBounds(0, 0, image.width, image.height)
            if (mode == TopBackground.PARTIAL && !bounds.isEmpty) {
                val colors = IntArray(9) { TopBackground.erase(mode, it / 8f) shl 24 }
                paint.shader = LinearGradient(0f, 0f, 0f, image.height * .96f, colors, null, Shader.TileMode.CLAMP)
            }
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            canvas.drawRect(bounds, paint)
            if (backing.alpha > 0) canvas.drawRect(bounds, backing)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private inner class SkinCover(val views: Header, val mode: String, val surface: Int) {
        // Container overlays would cover the controls. Put feed slices at the
        // artwork's depth, without changing the host's GONE images or hit targets.
        private fun Plane.host(): View = image ?: View(container.context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val upperHost = views.upper.host()
        val lowerHost = views.lower.host()

        fun attach() {
            if (views.upper.image == null) views.top.addView(upperHost, 0, FrameLayout.LayoutParams(-1, -1))
            if (views.lower.image == null) views.tabs.addView(lowerHost, 0, FrameLayout.LayoutParams(-1, -1))
            setVisible(true)
        }

        private val feed = HomeHeaderFeed(views.top, views.tabs, views.pager, ::id, surface, mode)
        private val status = activity.window.insetsController
        private var originalStatus: Int? = null
        // Keep the original upper artwork even when the toolbar has collapsed.
        private val top = views.upper.image?.takeIf { mode == TopBackground.ALL }?.let { SkinEraser(it, mode) }
        private val tabs = views.lower.image?.takeIf { mode != TopBackground.OFF }?.let { SkinEraser(it, mode) }
        val gutter get() = feed.gutter

        private var visible = false

        fun setVisible(value: Boolean) {
            if (visible == value) return
            visible = value
            if (!value) {
                feed.setVisible(false, upperHost, lowerHost)
                top?.detach()
                tabs?.detach()
                originalStatus?.let { status?.setSystemBarsAppearance(it, APPEARANCE_LIGHT_STATUS_BARS) }
                originalStatus = null
                return
            }
            resize()
            top?.attach()
            tabs?.attach()
            feed.setVisible(true, upperHost, lowerHost)
            if (status != null && mode != TopBackground.OFF) {
                val before = status.systemBarsAppearance and APPEARANCE_LIGHT_STATUS_BARS
                val desired = if (dark) 0 else APPEARANCE_LIGHT_STATUS_BARS
                if (before != desired) {
                    originalStatus = before
                    status.setSystemBarsAppearance(desired, APPEARANCE_LIGHT_STATUS_BARS)
                }
            }
        }

        fun resize() {
            feed.align()
            top?.resize(gutter)
            tabs?.resize(gutter)
        }

        fun draw(layer: Plane, canvas: Canvas) {
            if (layer === views.upper) {
                top?.draw(canvas)
                feed.sampleUpper(canvas)
            } else tabs?.draw(canvas)
        }

        fun sample(canvas: Canvas) = feed.sample(canvas)

        fun detach() {
            setVisible(false)
            feed.detach()
            if (views.upper.image == null) views.top.removeView(upperHost)
            if (views.lower.image == null) views.tabs.removeView(lowerHost)
        }
    }

    private var cover: SkinCover? = null
    private val backgroundId by lazy { activity.resources.externalIdentifier("Wh0", "color", activity.packageName) }

    private fun homeSurface(): Int {
        val night = try {
            Reflector.callStaticMethod(Class.forName("com.bilibili.lib.ui.util.MultipleThemeUtils", false,
                activity.classLoader), "isNightTheme", activity) as Boolean
        } catch (_: Exception) {
            activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        if (backgroundId != 0) {
            val color = try {
                Reflector.callStaticMethod(Class.forName("com.bilibili.magicasakura.utils.ThemeUtils", false,
                    activity.classLoader), "getColorById", activity, backgroundId) as Int
            } catch (_: Exception) { activity.getColor(backgroundId) }
            if (Color.alpha(color) == 255 && (Color.luminance(color) < .45f) == night) return color
        }
        return if (night) Color.rgb(24, 25, 28) else Color.WHITE
    }

    private fun tint(view: View, paint: Paint) {
        if (view.layerType != View.LAYER_TYPE_NONE) return
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
        foreground.add(view)
    }

    private var channelAccent = Color.TRANSPARENT
    private var skinLight = false
    private var away = false
    private val actionButtons = mutableListOf<Binding>()
    private val actionIcons = mutableListOf<View>()

    private val resizedArtwork = mutableListOf<Triple<View, Int, Int>>()

    private fun fitActionArtwork(action: ViewGroup, avatar: View) {
        // The centered campaign photo is independent of the glyph, animation and badge.
        val image = action.uniqueChild("animator_icon") as? ImageView ?: return
        if (action.uniqueChild("lottie_icon") !is ImageView || action.uniqueChild("svga_iv") !is ImageView) return
        val params = image.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
        if (params.gravity != android.view.Gravity.CENTER || params.width != params.height || params.width <= 0) return
        val density = image.resources.displayMetrics.density
        val diameter = minOf(avatar.width, avatar.height, (HomeGlassSurfaces.CAPSULE_HEIGHT_DP * density).roundToInt())
        val size = diameter - (2 * density).roundToInt()
        if (size <= params.width) return
        resizedArtwork.add(Triple(image, params.width, size))
        params.width = size
        params.height = size
        image.layoutParams = params
    }

    private fun tintActions(actions: List<View>) {
        val ink = Paint().apply {
            colorFilter = PorterDuffColorFilter(if (dark) Color.WHITE else Color.rgb(47, 49, 54), PorterDuff.Mode.SRC_IN)
        }
        for (action in actions.filterIsInstance<ViewGroup>()) {
            // Only the base glyph follows the toolbar foreground. The host swaps
            // in full-color campaign artwork and animations on separate layers.
            val icon = action.uniqueChild("icon") as? ImageView ?: continue
            if (icon.layerType != View.LAYER_TYPE_NONE) continue
            icon.setLayerType(View.LAYER_TYPE_HARDWARE, ink)
            actionIcons.add(icon)
        }
    }

    private fun clearActions() {
        badges.clear()
        actionButtons.forEach { it.restore() }
        actionButtons.clear()
        for ((image, original, applied) in resizedArtwork) {
            val params = image.layoutParams ?: continue
            if (params.width != applied || params.height != applied) continue
            params.width = original
            params.height = original
            image.layoutParams = params
        }
        resizedArtwork.clear()
        for (icon in actionIcons) {
            if (icon.layerType == View.LAYER_TYPE_HARDWARE) icon.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        actionIcons.clear()
    }

    private var labelsReplaced = false

    fun consumeLabelChange(): Boolean = labelsReplaced.also { labelsReplaced = false }

    private fun bindActions(views: Header) {
        clearActions()
        if (dark != skinLight) tintActions(views.actions)
        for (action in views.actions) {
            if (action is ViewGroup) fitActionArtwork(action, views.photo)
            val binding = Binding(action, true, null)
            actionButtons.add(binding)
            binding.ensureGlass()
        }
    }

    // Bottom tabs hide the primary page but leave the shared skin plane visible.
    // Keep the measured lenses and list insets until the actual home views detach.
    private fun hideWhileAway(views: Header): Boolean {
        if (views.tabs.isShown && views.top.isShown && views.toolbar.isShown) return false
        if (!views.tabs.isAttachedToWindow || !views.top.isAttachedToWindow || !views.toolbar.isAttachedToWindow) {
            clear()
        } else {
            away = true
            toolbarSurfaces?.hide()
            cover?.setVisible(false)
        }
        return true
    }

    fun update(config: Config) {
        val glass = config.b("HOME_GLASS_TOP_BAR")
        val mode = config.s(TopBackground.KEY)
        if ((!glass && mode == TopBackground.OFF) || !activity.acceptsPortraitInsets()) return clear()
        try {
            val current = header
            if (current != null && glass && channels != null && hideWhileAway(current)) return
            val views = resolve()
            if (views == null) {
                // Resume can precede inflation. Retry on the existing update tick, without
                // consuming the warning for an incompatible layout or capture failure.
                if (header != null) clear()
                if (!warnedMissing) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (missingSince == 0L) missingSince = now
                    if (now - missingSince >= 3000L) {
                        HookRuntime.log("HOME_TOP_GLASS_UNAVAILABLE: home header missing for 3s")
                        warnedMissing = true
                    }
                }
                return
            }
            missingSince = 0L
            val top = views.top
            val tabs = views.tabs
            val toolbar = views.toolbar
            if (!top.isShown || !tabs.isShown || !toolbar.isShown || top.width <= 0 ||
                tabs.width != top.width || tabs.height <= 0 || toolbar.height <= 0 ||
                !top.isHardwareAccelerated) return clear()
            if (!glass && views.upper.image == null && views.lower.image == null) return clear()
            val material = if (glass && config.b("HOME_FLOATING_GLASS_EFFECTS")) SoftGlassParameters.from(config).navigation else null
            // Skins can use white labels even when the system theme is light.
            val lightText = Color.luminance(views.title.currentTextColor) > .45f
            val theme = homeSurface()
            val night = Color.luminance(theme) < .45f
            val surface = theme
            // Unlock can rebuild the channel labels without replacing their strip.
            // TabSlots checks each cell, so retain the feed insets and both glass layers.
            if (glass && current != null && current != views && channels != null &&
                current.copy(title = views.title, actions = views.actions) == views) {
                if (current.title !== views.title) labelsReplaced = true
                if (current.actions != views.actions) bindActions(views)
                channels?.views = views
                header = views
            }
            away = false
            if (views != header || material != recipe || dark != night || skinLight != lightText || surface != cover?.surface ||
                glass != (channels != null) || mode != (cover?.mode ?: TopBackground.OFF)) {
                clear()
                header = views
                recipe = material
                skinLight = lightText
                dark = night
                if (dark != lightText) {
                    val ink = Paint().apply {
                        colorFilter = PorterDuffColorFilter(if (dark) Color.WHITE else Color.rgb(47, 49, 54), PorterDuff.Mode.SRC_IN)
                    }
                    if (!glass) tint(views.strip, ink)
                    tint(views.tools, ink)
                }
                if (!glass && dark != lightText) tintActions(views.actions)
                // OFF keeps the native artwork but still needs the scrolling feed.
                val skin = SkinCover(views, mode, surface)
                cover = skin
                skin.attach()
                if (mode != TopBackground.OFF) FeatureProbe.BACKDROP.applied()
                if (!glass) return
                backdrop = material?.let { Backdrop(views, skin).also { scene -> scene.refresh() } }
                val upper = HomeGlassSurfaces(activity, skin.upperHost, backdrop?.node, dark)
                toolbarSurfaces = upper
                upper.attach()
                val lower = HomeGlassSurfaces(activity, skin.lowerHost, backdrop?.node, dark)
                channelSurfaces = lower
                lower.attach(pager = views.pager)
                fun bind(view: View, circle: Boolean, photo: View? = null) {
                    val binding = Binding(view, circle, photo)
                    buttons.add(binding)
                    binding.ensureGlass()
                }
                bind(views.avatar, true, views.photo)
                bind(views.search, false)
                bindActions(views)
                // Keep the host's animated search text and icon, tint only their foreground.
                val paint = Paint().apply {
                    colorFilter = PorterDuffColorFilter(if (dark) Color.WHITE else Color.DKGRAY, PorterDuff.Mode.SRC_IN)
                }
                for (name in listOf("search_icon", "search_text")) {
                    val child = views.search.findViewById<View>(id(name)) ?: continue
                    tint(child, paint)
                }
                channels = Channels(views, lower)
            }
            if (glass) {
                val accent = FloatingBarColors.accent(activity, config, dark)
                channelAccent = accent.primary
                badges.update(views.actions, views.strip, accent)
            }
            channels?.alignToolbar()
            if (glass) FeatureProbe.HOME_TOP.applied()
        } catch (e: Exception) {
            clear()
            if (!warned) HookRuntime.log("HOME_TOP_GLASS_UNSUPPORTED: $e")
            warned = true
        }
    }

    fun align(config: Config) {
        var views = header ?: return
        try {
            if (channels != null && hideWhileAway(views)) return
            if (away || !views.title.isAttachedToWindow) {
                update(config)
                // Align the replacement labels in this pre-draw, before the host
                // can paint them with its unadjusted skin and spacing.
                views = header ?: return
                if (away) return
            }
            cover?.setVisible(true)
            cover?.resize()
            backdrop?.refresh()
            val upper = toolbarSurfaces ?: return
            val lower = channelSurfaces ?: return
            val channels = channels ?: return
            upper.begin(backdrop?.origin, views.toolbar)
            lower.begin(backdrop?.origin)
            for (button in buttons) {
                button.ensureGlass()
                upper.control(button.photo ?: button.view, button.circle, channels.capsuleHeight)
            }
            for (button in actionButtons) {
                button.ensureGlass()
                upper.control(button.view, true, channels.capsuleHeight)
            }
            upper.commit()
            val normal = if (dark == skinLight) null else if (dark) Color.WHITE else Color.rgb(47, 49, 54)
            channels.align(channelAccent, normal)
            lower.commit()
        } catch (failure: RuntimeException) {
            clear()
            if (!warned) HookRuntime.log("HOME_TOP_GLASS_CAPTURE_FAILED: $failure")
            warned = true
        }
    }

    fun clear() {
        missingSince = 0L
        if (header == null) return
        away = false
        labelsReplaced = false
        clearActions()
        for (binding in buttons) binding.restore()
        buttons.clear()
        for (view in foreground) {
            if (view.layerType == View.LAYER_TYPE_HARDWARE) view.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        foreground.clear()
        toolbarSurfaces?.dispose()
        toolbarSurfaces = null
        channelSurfaces?.dispose()
        channelSurfaces = null
        cover?.detach()
        cover = null
        backdrop = null
        channels?.clear()
        channels = null
        header = null
        recipe = null
    }

}
