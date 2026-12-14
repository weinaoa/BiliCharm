/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.ProgressiveTopBarDefaults
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.withTranslation
import kotlin.math.roundToInt
import androidx.annotation.RequiresApi
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationGlassParameters

/** The home skin is split across two image planes behind the native controls. */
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

    private data class Header(
        val top: ImageView, val tabs: ImageView, val toolbar: ViewGroup, val title: TextView,
        val avatar: View, val photo: View, val search: View, val actions: List<View>,
        val strip: ViewGroup, val tools: ViewGroup, val category: View, val compactSearch: View, val pager: ViewGroup?
    )
    private fun resolve(): Header? {
        val drawer = activity.findViewById<ViewGroup>(id("drawer")) ?: return null
        val content = drawer.uniqueChild("content_layout") as? ViewGroup ?: return null
        val root = content.uniqueChild("coordinatorLayout") as? ViewGroup ?: return null
        val skin = root.uniqueChild("main_top_layout") as? ViewGroup ?: return null
        val top = skin.uniqueChild("main_top_bg") as? ImageView ?: return null
        val bar = root.uniqueChild("app_bar") as? ViewGroup ?: return null
        val toolbar = bar.uniqueChild("nav_top_bar") as? ViewGroup ?: return null
        val page = root.uniqueChild("content") as? ViewGroup ?: return null
        val primary = page.uniqueChild("primary_multi_page_layout") as? ViewGroup ?: return null
        val row = primary.uniqueChild("tabs_layout") as? ViewGroup ?: return null
        val tabs = row.uniqueChild("tabs_bg_view") as? ImageView ?: return null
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
        return Header(top, tabs, toolbar, title, avatar, photo, search, actions, strip, tools, category, compact, primary.uniqueChild("pager") as? ViewGroup)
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
    private class Backdrop(val views: Header, val cover: SkinCover?) {
        val node = RenderNode("Home skin")
        val origin = IntArray(2)
        private val offset = IntArray(2)
        private var topImage: Drawable? = null
        private var tabImage: Drawable? = null
        private var split = -1
        private var fadeStart = 0
        private var skinTint = 0
        private var left = 0
        private val topMatrix = Matrix()
        private val tabMatrix = Matrix()
        fun refresh(): Boolean {
            val (top, tabs) = views
            top.getLocationInWindow(origin)
            tabs.getLocationInWindow(offset)
            val x = offset[0] - origin[0]
            val y = offset[1] - origin[1]
            val bleed = if (cover == null) 0 else tabs.height
            val height = maxOf(top.height, y + tabs.height + bleed)
            val fade = cover?.fadeStart ?: 0
            val tint = cover?.skinTint ?: 0
            if (node.hasDisplayList() && split == y && fadeStart == fade && skinTint == tint &&
                node.width == top.width && node.height == height &&
                topImage === top.drawable && tabImage === tabs.drawable && left == x &&
                topMatrix == top.imageMatrix && tabMatrix == tabs.imageMatrix) return false
            split = y
            fadeStart = fade
            skinTint = tint
            left = x
            topMatrix.set(top.imageMatrix)
            tabMatrix.set(tabs.imageMatrix)
            topImage = top.drawable
            tabImage = tabs.drawable
            node.setPosition(0, 0, top.width, height)
            val canvas = node.beginRecording()
            try {
                fun plane(view: ImageView, x: Int, y: Int) {
                    canvas.withTranslation(x.toFloat(), y.toFloat()) {
                        clipRect(0, 0, view.width, view.height)
                        view.background?.draw(this)
                        withTranslation(view.paddingLeft.toFloat(), view.paddingTop.toFloat()) {
                            concat(view.imageMatrix)
                            view.drawable?.draw(this)
                        }
                        cover?.draw(view, this)
                    }
                }
                plane(top, 0, 0)
                plane(tabs, x, y)
                if (cover != null) canvas.withTranslation(x.toFloat(), y.toFloat()) {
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
    private var channels: Channels? = null

    /** A bold selection changes the widths of the native wrap-content tabs. Keep labels
     * anchored in row coordinates so the strip can still scroll and animate its indicator.
     * Writing cell widths triggers the host's equal-width layout on the next measure. */
    private class TabSlots(private val first: TextView) {
        private class Slot(val cell: ViewGroup, val title: TextView) {
            val text = title.text.toString()
            val originalX = title.translationX
            val anchor = center()
            var appliedX = originalX

            fun center() = cell.left + (title.left + title.right) * .5f
        }

        private val slots = mutableListOf<Slot>()
        private var warned = false

        fun align() {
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
            }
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
            for (slot in slots) {
                if (slot.title.translationX == slot.appliedX) slot.title.translationX = slot.originalX
            }
            slots.clear()
        }
    }

    /** Preserve the host's own reveal animation and the native hit targets. */
    private class Channels(var views: Header, val surfaces: HomeGlassSurfaces) {
        private val row = views.tabs
        private val slots = TabSlots(views.title)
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
            val edge = at[0] - x + last.width / 2f + minOf(last.width, last.height) * .42f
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

        fun align() {
            val search = views.compactSearch
            val tools = views.tools
            if (search.width <= 0 || tools.width <= 0 || row.height <= 0) return
            val gap = (row.height * .055f).toInt()
            val diameter = row.height - 2 * gap
            // Host interpolation can settle one pixel beyond the hidden endpoint.
            val reveal = (tools.width - search.left).coerceIn(0, search.width)
            val progress = when {
                reveal <= 1 -> 0f
                reveal >= search.width - 1 -> 1f
                else -> reveal.toFloat() / search.width
            }
            val right = row.width - inset
            val spacing = (row.height * .18f).toInt()
            val size = (diameter * progress).roundToInt()
            val end = right - size - (spacing * progress).roundToInt()
            surfaces.add(inset, gap, end, row.height - gap)
            // The search hit box is wider than the lens. Centre them together at full reveal.
            shift = -inset + (reveal - size) * .5f
            alignLens(progress, reveal)
            tools.translationX = toolsOffset + shift
            views.strip.translationX = stripOffset + indent
            // Let the native end fade extend into the empty leading space of the menu
            // hit box. The host already subtracts the revealed search width from the strip.
            // As search separates, stop the fade before the menu glyph's leading edge.
            val fadeAllowance = views.category.width * (.61f - .19f * progress)
            val width = (tools.left + shift - indent + reveal + fadeAllowance).roundToInt()
            val params = views.strip.layoutParams
            if (width > diameter && params.width != width) {
                params.width = width
                views.strip.layoutParams = params
                appliedWidth = width
            }
            // The first pre-draw still has the wider native strip. Wait for our inset
            // before taking anchors, otherwise labels sit off-centre over the indicator.
            if (views.strip.width == width) slots.align()
            // During a pager fling the host scrolls text right to the rectangular strip
            // edge. Keep glyphs inside the round cap and out from beneath the menu.
            val textEnd = (tools.left + shift - indent + views.category.width * .42f).roundToInt()
            stripClip.set(diameter / 4, gap, minOf(width, textEnd), row.height - gap)
            if (originalClip != null && !stripClip.intersect(originalClip)) stripClip.setEmpty()
            if (!views.strip.getClipBounds(currentClip) || currentClip != stripClip) {
                views.strip.clipBounds = stripClip
            }
            if (size > 1) {
                val top = (row.height - size) / 2
                surfaces.add(right - size, top, right, top + size)
            }
        }

        fun clear() {
            slots.clear()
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

    private var warned = false

    // Both the native skin and the glass sample use the same cover, without changing host drawables.
    private inner class SkinCover(val views: Header, val mode: String, val surface: Int, private val glass: Boolean) {
        private val feed = HomeHeaderFeed(views.top, views.tabs, views.pager, ::id, glass, surface, mode)
        private val status = activity.window.insetsController
        private var originalStatus: Int? = null
        private val top: Drawable = if (mode == TopBackground.PARTIAL) GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            val clear = surface and 0xffffff
            setColors(intArrayOf(clear, clear, surface), floatArrayOf(0f, .55f, 1f))
        } else (if (mode == TopBackground.OFF) Color.TRANSPARENT else surface).toDrawable()
        private val location = IntArray(2)
        val fadeStart get() = top.bounds.top
        var skinTint = 0
            private set
        private val tabs: Drawable = when {
            mode == TopBackground.OFF -> Color.TRANSPARENT.toDrawable()
            glass && mode == TopBackground.PARTIAL -> GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(surface, surface))
            else -> surface.toDrawable()
        }
        private val base = Paint().apply { color = surface }

        private var visible = false

        fun setVisible(value: Boolean) {
            if (visible == value) return
            visible = value
            if (!value) {
                feed.setVisible(false)
                views.top.overlay.remove(top)
                views.tabs.overlay.remove(tabs)
                originalStatus?.let { status?.setSystemBarsAppearance(it, APPEARANCE_LIGHT_STATUS_BARS) }
                originalStatus = null
                return
            }
            resize()
            views.top.overlay.add(top)
            views.tabs.overlay.add(tabs)
            feed.setVisible(true)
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
            // Keep the fade relative to the visible artwork as the toolbar slides offscreen.
            views.top.getLocationInWindow(location)
            val hidden = if (mode == TopBackground.PARTIAL) (-location[1]).coerceIn(0, views.top.height) else 0
            top.setBounds(0, hidden, views.top.width, views.top.height)
            tabs.setBounds(0, 0, views.tabs.width, views.tabs.height)
            feed.align()
            // Release the solid tab backing as the feed arrives. The two skin
            // planes meet at the same opacity, including during toolbar collapse.
            if (glass && top is GradientDrawable) {
                val collapse = hidden.toFloat() / views.toolbar.height.coerceAtLeast(1)
                val reveal = TopBackground.reveal(collapse, feed.overlap)
                if (skinTint != reveal) {
                    skinTint = reveal
                    top.alpha = 255 - reveal
                    // Carry the skin through the channel row, easing into the page
                    // color only at the bottom, even with no card under the header.
                    val start = (surface and 0xffffff) or ((255 - reveal) shl 24)
                    (tabs as GradientDrawable).setColors(intArrayOf(start, surface))
                }
            } else if (top is GradientDrawable) {
                val tint = (feed.overlap * ProgressiveTopBarDefaults.OverlayTopAlpha * 120).roundToInt()
                if (skinTint != tint) {
                    skinTint = tint
                    val start = (surface and 0xffffff) or (tint shl 24)
                    top.setColors(intArrayOf(start, start, surface), floatArrayOf(0f, .55f, 1f))
                }
            }
        }

        fun draw(view: ImageView, canvas: Canvas) {
            (if (view === views.top) top else tabs).draw(canvas)
            if (view === views.top) feed.sampleUpper(canvas)
        }

        fun sample(canvas: Canvas) {
            canvas.drawRect(0f, views.tabs.height.toFloat(), views.tabs.width.toFloat(),
                2f * views.tabs.height, base)
            feed.sample(canvas)
        }

        fun detach() {
            setVisible(false)
            feed.detach()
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

    private var skinLight = false
    private var away = false
    private val actionButtons = mutableListOf<Binding>()
    private val actionIcons = mutableListOf<View>()

    private fun tintActions(actions: List<View>) {
        val ink = Paint().apply {
            colorFilter = PorterDuffColorFilter(if (dark) Color.WHITE else Color.rgb(47, 49, 54), PorterDuff.Mode.SRC_IN)
        }
        for (action in actions.filterIsInstance<ViewGroup>()) {
            for (i in 0 until action.childCount) {
                val icon = action.getChildAt(i)
                if (icon is ImageView && icon.id != id("bili_badge_view") && icon.layerType == View.LAYER_TYPE_NONE) {
                    icon.setLayerType(View.LAYER_TYPE_HARDWARE, ink)
                    actionIcons.add(icon)
                }
            }
        }
    }

    private fun clearActions() {
        actionButtons.forEach { it.restore() }
        actionButtons.clear()
        for (icon in actionIcons) {
            if (icon.layerType == View.LAYER_TYPE_HARDWARE) icon.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        actionIcons.clear()
    }

    private fun bindActions(views: Header) {
        clearActions()
        if (dark != skinLight) tintActions(views.actions)
        for (action in views.actions) {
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
                if (!warned) HookRuntime.log("HOME_TOP_GLASS_UNSUPPORTED: home header unavailable")
                warned = true
                return clear()
            }
            val (top, tabs, toolbar) = views
            if (!top.isShown || !tabs.isShown || !toolbar.isShown || top.width <= 0 ||
                tabs.width != top.width || tabs.height <= 0 || toolbar.height <= 0 ||
                !top.isHardwareAccelerated) return clear()
            if (glass && (top.parent !is android.widget.FrameLayout || tabs.parent !is android.widget.FrameLayout)) {
                if (!warned) HookRuntime.log("HOME_TOP_GLASS_UNSUPPORTED: unexpected host planes")
                warned = true
                return clear()
            }
            val material = if (glass && config.b("HOME_FLOATING_GLASS_EFFECTS")) SoftGlassParameters.from(config).navigation else null
            // Skins can use white labels even when the system theme is light.
            val lightText = Color.luminance(views.title.currentTextColor) > .45f
            val theme = homeSurface()
            val night = Color.luminance(theme) < .45f
            val surface = theme
            // The host replaces only the menu items when returning from another bottom tab.
            // Rebind those controls without disposing either measured Compose surface.
            if (glass && current != null && current.actions != views.actions &&
                current.copy(actions = views.actions) == views && channels != null) {
                bindActions(views)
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
                    tint(views.strip, ink)
                    tint(views.tools, ink)
                }
                if (!glass && dark != lightText && mode != TopBackground.PARTIAL) tintActions(views.actions)
                // OFF keeps the native artwork but still needs the scrolling feed.
                cover = SkinCover(views, mode, surface, glass)
                cover?.setVisible(true)
                if (!glass) return
                backdrop = material?.let { Backdrop(views, cover).also { scene -> scene.refresh() } }
                val upper = HomeGlassSurfaces(activity, views.top, backdrop?.node, dark)
                toolbarSurfaces = upper
                upper.attach()
                val lower = HomeGlassSurfaces(activity, views.tabs, backdrop?.node, dark)
                channelSurfaces = lower
                lower.attach()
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
            channels?.alignToolbar()
        } catch (e: Exception) {
            clear()
            if (!warned) HookRuntime.log("HOME_TOP_GLASS_UNSUPPORTED: $e")
            warned = true
        }
    }

    fun align(config: Config) {
        val views = header ?: return
        try {
            if (channels != null && hideWhileAway(views)) return
            if (away) {
                update(config)
                if (header == null || away) return
            }
            cover?.setVisible(true)
            cover?.resize()
            backdrop?.refresh()
            val upper = toolbarSurfaces ?: return
            val lower = channelSurfaces ?: return
            upper.begin(backdrop?.origin, header?.toolbar)
            lower.begin(backdrop?.origin)
            for (button in buttons) {
                button.ensureGlass()
                upper.control(button.photo ?: button.view, button.circle && button.photo == null)
            }
            for (button in actionButtons) {
                button.ensureGlass()
                upper.control(button.view, true)
            }
            upper.commit()
            channels?.align()
            lower.commit()
        } catch (failure: RuntimeException) {
            clear()
            if (!warned) HookRuntime.log("HOME_TOP_GLASS_CAPTURE_FAILED: $failure")
            warned = true
        }
    }

    fun clear() {
        if (header == null) return
        away = false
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
