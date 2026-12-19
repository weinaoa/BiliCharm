// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import androidx.core.view.isVisible
import com.weinaoa.bilicharm.hypermodifier.runtime.NativeGpuBackdrop
import android.graphics.RenderNode
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationGlassRuntime
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassSurface
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.*
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.view.children
import kotlin.math.roundToInt

/** Delegate selection to the native tabs. The native danmaku input retains its touch targets. */
@RequiresApi(33)
internal class VideoDetailHeader(private val activity: Activity, private val decor: View) {
    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()
    private fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
    private val boardId by lazy { id("tabs_back_board") }
    private val tabId by lazy { id("tabs") }
    private val titleId by lazy { id("tab_title") }
    private val pagerId by lazy { id("pager") }
    private val introId by lazy { id("recycler") }
    private val commentsId by lazy { id("cmt3_recycler") }
    private val inputId by lazy { id("danmaku_input_parent") }
    private val shadowId by lazy { id("shadow_dig") }
    private val countId by lazy { id("tab_sub_title") }
    private fun icon(name: String) = activity.resources.externalIdentifier(name, "drawable", activity.packageName)
        .takeIf { it > 0 }?.let { activity.getDrawable(it)?.toBitmap()?.asImageBitmap() }
    private val onIcon by lazy { icon("ic_danmaku_opened") }
    private val offIcon by lazy { icon("ic_danmaku_closed") }
    private var binding: Binding? = null
    private var retryAt = 0L
    private var failed = false
    private var reported = false

    private fun ViewGroup.unique(key: Int) = if (key > 0) children.singleOrNull { it.id == key } else null

    private fun resolve(config: Config): Binding? {
        val board = if (boardId > 0) decor.findViewById<View>(boardId) else null
        val parent = board?.parent as? ViewGroup ?: return null
        val tabs = parent.unique(tabId) as? ViewGroup ?: return null
        val input = parent.unique(inputId) ?: return null
        if (parent.unique(boardId) !== board || parent.indexOfChild(board) >= parent.indexOfChild(tabs) ||
            parent.indexOfChild(tabs) >= parent.indexOfChild(input) || tabs.childCount != 1 ||
            tabs.alpha != 1f || input.alpha != 1f || titleId <= 0 || onIcon == null || offIcon == null) return null
        val strip = tabs.getChildAt(0) as? ViewGroup ?: return null
        if (strip.childCount != 2 || strip.children.any { it.findViewById<View>(titleId) !is TextView }) return null
        val pager = parent.unique(pagerId) as? ViewGroup ?: return null
        if (input.translationX != 0f || input.translationY != 0f || input.scaleX != 1f || input.scaleY != 1f) return null
        val viewport = VideoHeaderViewport.bind(pager, tabId, introId, commentsId, board.height, dp(52)) ?: return null
        return Binding(board, tabs, strip, input, parent.unique(shadowId), config, pager, viewport)
    }

    fun update(config: Config) {
        if (failed || !config.b("VIDEO_GLASS_TOP_BAR") || !activity.acceptsPortraitInsets()) {
            clear()
            return
        }
        try {
            val current = binding
            if (current != null && current.config === config && current.align()) return
            clear()
            val now = SystemClock.uptimeMillis()
            if (now < retryAt) return
            retryAt = now + 500
            val next = resolve(config)
            if (next == null || !next.ready()) {
                if (!reported && decor.isLaidOut && decor.hasWindowFocus()) {
                    reported = true
                    HookRuntime.log("VIDEO_HEADER_WAITING: native tab and danmaku pair unavailable")
                }
                return
            }
            binding = next
            next.attach()
            next.align()
        } catch (error: Throwable) {
            failed = true
            clear()
            HookRuntime.log("VIDEO_HEADER_UNSUPPORTED: $error")
        }
    }

    fun clear() {
        val old = binding ?: return
        binding = null
        old.dispose()
    }

    private inner class Binding(
        val board: View, val tabs: ViewGroup, val strip: ViewGroup, val input: View,
        val shadow: View?, val config: Config, val pager: ViewGroup, val viewport: VideoHeaderViewport
    ) {
        private val boardAlpha = board.alpha
        private val oldAlpha = shadow?.alpha
        private val width = board.width
        private val height = board.height
        private var glass: HomeGlassSurfaces? = null
        private var scene: RenderNode? = null
        private var items by mutableStateOf(emptyList<MiuixFloatingTabItem>())
        private var selected by mutableStateOf("0")
        private var inputWidth by mutableIntStateOf(0)
        private var margin by mutableIntStateOf(0)
        private val barHeight = dp(40)
        private var hidden = false
        private val first = strip.getChildAt(0)
        private val second = strip.getChildAt(1)
        private val intro = first.findViewById<TextView>(titleId)
        private val comments = second.findViewById<TextView>(titleId)
        private val count = if (countId > 0) second.findViewById<TextView>(countId) else null
        private var previousCount = ""

        fun ready(): Boolean {
            if (!board.isShown || (!tabs.isShown && !(hidden && tabs.visibility == View.INVISIBLE)) || !input.isShown || !board.isAttachedToWindow ||
                board.parent !== tabs.parent || input.parent !== tabs.parent || strip.parent !== tabs ||
                board.width != width || board.height != height || board.left != 0 || board.top != 0 ||
                tabs.left != 0 || tabs.top != 0 || tabs.height != height || strip.childCount != 2 ||
                strip.left != 0 || tabs.scrollX != 0 || input.height < height * .6f ||
                input.top < 0 || input.bottom > height || input.width <= 0 || input.right >= width ||
                tabs.translationY != 0f) return false
            return strip.getChildAt(0) === first && strip.getChildAt(1) === second &&
                first.isClickable && second.isClickable && first.width > 0 && second.width > 0 &&
                first.left == 0 && first.right == second.left && input.left > width / 2 &&
                input.height > 0 && input.right > input.left && intro.text.isNotBlank() && comments.text.isNotBlank()
        }

        fun attach() {
            val dark = runCatching {
                Reflector.callStaticMethod(Class.forName("com.bilibili.lib.ui.util.MultipleThemeUtils", false,
                    activity.classLoader), "isNightTheme", activity) == true
            }.getOrDefault(activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES)
            SoftGlassRuntime.update(config)
            viewport.extend()
            board.alpha = 0f
            // Retain the sibling pager only. Its display list moves with scrolling
            // without including the player or recursively capturing these controls.
            if (config.b("HOME_FLOATING_GLASS_EFFECTS")) {
                NativeGpuBackdrop.retainedNode(pager)?.let { source ->
                    // Fill transparent row gaps with the native window color, then
                    // sample the entire viewport with space for the blur kernel.
                    val bleed = NavigationGlassRuntime.paddingPx(activity.resources.displayMetrics.density)
                    val surface = generateSequence<View>(pager) { it.parent as? View }
                        .mapNotNull { (it.background as? ColorDrawable)?.color }
                        .firstOrNull { Color.alpha(it) == 255 && (Color.luminance(it) < .45f) == dark }
                        ?: if (dark) 0xff18191c.toInt() else Color.WHITE
                    scene = RenderNode("VideoHeaderContent").apply {
                        setPosition(0, 0, board.width + 2 * bleed, viewport.headerHeight + 2 * bleed)
                        val canvas = beginRecording()
                        try {
                            canvas.drawColor(surface)
                            canvas.translate(bleed.toFloat(), bleed.toFloat())
                            canvas.drawRenderNode(source)
                        } finally { endRecording() }
                    }
                }
            }
            align()
            val layer = HomeGlassSurfaces(activity, board, scene, dark, viewport.headerHeight) { backdrop -> Controls(backdrop) }
            glass = layer
            layer.attach(after = tabs)
            layer.begin(null)
            layer.commit()
        }

        fun align(): Boolean {
            if (!ready() || !viewport.update()) return false
            selected = if (second.isSelected) "1" else "0"
            val current = count?.takeIf { it.isVisible }?.text?.toString().orEmpty()
            if (items.isEmpty() || current != previousCount) {
                previousCount = current
                items = listOf(
                    MiuixFloatingTabItem("0", intro.text.toString()),
                    MiuixFloatingTabItem("1", (comments.text.toString() + " " + current).trimEnd())
                )
            }
            inputWidth = maxOf(barHeight, input.width)
            margin = width - input.right
            // Preserve Compose's two hit targets while matching the visible capsule.
            input.scaleY = barHeight.toFloat() / input.height
            input.scaleX = inputWidth.toFloat() / input.width
            input.translationY = (viewport.headerHeight - input.top - input.bottom) / 2f
            input.translationX = (input.width - inputWidth) / 2f
            return true
        }

        @Composable
        private fun Controls(backdrop: LayerBackdrop?) {
            val density = LocalDensity.current
            val h = with(density) { barHeight.toDp() }
            val w = with(density) { inputWidth.toDp() }
            val inset = with(density) { margin.toDp() }
            val expanded = inputWidth > barHeight * 2
            val shape = MiuixFloatingTabBarDefaults.ContainerShape
            Row(Modifier.fillMaxSize().padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                MiuixFloatingTabBar(
                    items = items, selectedKey = selected,
                    onItemSelected = { item ->
                        if (binding === this@Binding && ready()) {
                            (if (item.key == "0") first else second).performClick()
                        }
                    },
                    modifier = Modifier.weight(1f, fill = false).widthIn(max = 188.dp),
                    height = h, maximumWidth = 188.dp, backdrop = backdrop, shadowVisible = false,
                    geometryOverride = FloatingNavigationGeometryOverride()
                )
                Spacer(Modifier.width(10.dp))
                SoftGlassSurface(Modifier.size(w, h),
                    shape = shape, backdrop = backdrop) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        if (expanded) {
                            Text("点我发弹幕", modifier = Modifier.weight(1f).padding(start = 13.dp),
                                style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f))
                        }
                        Box(Modifier.size(h), contentAlignment = Alignment.Center) {
                            Icon(checkNotNull(if (expanded) onIcon else offIcon), contentDescription = null,
                                modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            // Wait for composition before suppressing host artwork. The input remains
            // above the glass, including its native editor and switch hit testing.
            SideEffect {
                if (binding === this@Binding) {
                    hidden = true
                    tabs.visibility = View.INVISIBLE
                    input.alpha = .001f
                    shadow?.alpha = 0f
                }
            }
        }

        fun dispose() {
            board.alpha = boardAlpha
            viewport.restore()
            if (hidden && tabs.visibility == View.INVISIBLE) tabs.visibility = View.VISIBLE
            input.scaleX = 1f
            input.scaleY = 1f
            input.translationX = 0f
            input.translationY = 0f
            input.alpha = 1f
            if (oldAlpha != null) shadow?.alpha = oldAlpha
            glass?.dispose()
            scene?.discardDisplayList()
        }
    }
}
