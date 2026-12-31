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
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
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
    private val commentContainerId by lazy { id("container") }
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
    private var firstAttempt = 0L
    private var failed = false
    private var reported = false

    private fun ViewGroup.unique(key: Int) = if (key > 0) children.singleOrNull { it.id == key } else null

    // The loading Compose layer paints a static tab row while the real strip is empty.
    private val containerId by lazy { id("fl_tab_pager_container") }
    private var placeholder: View? = null
    private val crop = android.graphics.Rect()
    private val release = Runnable {
        placeholder?.let { if (it.clipBounds == crop) it.clipBounds = null }
        placeholder = null
    }

    private fun clipLoadingRow(now: Long) {
        if (placeholder != null || boardId <= 0 || now - firstAttempt >= 2000L) return
        val board = decor.findViewById<View>(boardId) ?: return
        val parent = board.parent as? ViewGroup ?: return
        val tabs = parent.unique(tabId) as? ViewGroup ?: return
        val strip = tabs.getChildAt(0) as? ViewGroup ?: return
        val container = parent.unique(containerId) ?: return
        if (parent.unique(boardId) !== board || parent.unique(pagerId) !is ViewGroup ||
            parent.unique(inputId)?.width != 0 || tabs.childCount != 1 || strip.childCount != 0 ||
            board.top != 0 || board.height <= 0 || board.bottom != tabs.bottom || board.width != parent.width) return
        val layer = parent.children.singleOrNull {
            it.id == View.NO_ID && it.javaClass.name == "androidx.compose.ui.platform.ComposeView" &&
                it.left == 0 && it.top == 0 && it.width == parent.width && it.height == parent.height &&
                it.isShown && parent.indexOfChild(it) > parent.indexOfChild(container)
        } ?: return
        if (layer.clipBounds != null || layer.height <= board.bottom) return
        crop.set(0, board.bottom, layer.width, layer.height)
        placeholder = layer
        layer.clipBounds = crop
        decor.postDelayed(release, 2000L - (now - firstAttempt))
    }

    private fun restorePlaceholder() {
        if (placeholder == null) return
        decor.removeCallbacks(release)
        release.run()
    }

    private fun commentTitle(tab: View): TextView? {
        tab.findViewById<View>(titleId)?.let { return it as? TextView }
        // Without a count the host replaces the title/count row with one unlabelled TextView.
        // The tab itself also contains a hidden default label, so only inspect its custom container.
        val container = (tab as? ViewGroup)?.unique(commentContainerId) as? ViewGroup ?: return null
        if (!container.isVisible || container.childCount != 1) return null
        return (container.getChildAt(0) as? TextView)?.takeIf { it.id == View.NO_ID && it.isVisible }
    }

    private fun resolve(config: Config): Binding? {
        val board = if (boardId > 0) decor.findViewById<View>(boardId) else null
        val parent = board?.parent as? ViewGroup ?: return null
        val tabs = parent.unique(tabId) as? ViewGroup ?: return null
        val input = parent.unique(inputId) ?: return null
        if (parent.unique(boardId) !== board || parent.indexOfChild(board) >= parent.indexOfChild(tabs) ||
            parent.indexOfChild(tabs) >= parent.indexOfChild(input) || tabs.childCount != 1 ||
            tabs.alpha != 1f || input.alpha != 1f || titleId <= 0 || onIcon == null || offIcon == null) return null
        val strip = tabs.getChildAt(0) as? ViewGroup ?: return null
        if (strip.childCount != 2) return null
        val intro = strip.getChildAt(0).findViewById<View>(titleId) as? TextView ?: return null
        val comments = commentTitle(strip.getChildAt(1)) ?: return null
        val pager = parent.unique(pagerId) as? ViewGroup ?: return null
        if (input.translationX != 0f || input.translationY != 0f || input.scaleX != 1f || input.scaleY != 1f) return null
        val viewport = VideoHeaderViewport.bind(pager, tabs, introId, commentsId, dp(52)) ?: return null
        return Binding(board, tabs, strip, input, parent.unique(shadowId), config, pager, viewport, intro, comments)
    }

    /** Defer just the attachment frame so the new Compose layer can be measured. */
    fun update(config: Config): Boolean {
        // finish() can precede the last draw of the exit animation. Keep the bound
        // header and pager in place until DetailFloatingBarHook clears them on destroy.
        if (binding != null && activity.isFinishing) return true
        if (failed || !config.b("VIDEO_GLASS_TOP_BAR") || !activity.acceptsPortraitInsets()) {
            clear()
            return true
        }
        try {
            val current = binding
            if (current != null && current.config === config && current.align()) return true
            if (current != null) clear()
            val now = SystemClock.uptimeMillis()
            if (now < retryAt) return true
            if (firstAttempt == 0L) firstAttempt = now
            // During inflation, retry on native draws. Back off on unsupported layouts.
            if (now - firstAttempt > 2000L) retryAt = now + 500
            val next = resolve(config)
            if (next == null || !next.ready()) {
                clipLoadingRow(now)
                if (!reported && decor.isLaidOut && decor.hasWindowFocus()) {
                    reported = true
                    HookRuntime.log("VIDEO_HEADER_WAITING: native tab and danmaku pair unavailable")
                }
                return true
            }
            firstAttempt = 0L
            retryAt = 0L
            restorePlaceholder()
            binding = next
            next.attach()
            FeatureProbe.VIDEO_TOP.applied()
            return false
        } catch (error: Throwable) {
            failed = true
            FeatureProbe.VIDEO_TOP.failed("布局失败")
            clear()
            HookRuntime.log("VIDEO_HEADER_UNSUPPORTED: $error")
            return true
        }
    }

    fun clear() {
        restorePlaceholder()
        val old = binding ?: return
        binding = null
        old.dispose()
    }

    private inner class Binding(
        val board: View, val tabs: ViewGroup, val strip: ViewGroup, val input: View,
        val shadow: View?, val config: Config, val pager: ViewGroup, val viewport: VideoHeaderViewport,
        private val intro: TextView, private val comments: TextView
    ) {
        private val boardAlpha = board.alpha
        private val oldAlpha = shadow?.alpha
        private val width = board.width
        private val height = board.height
        private var glass: HomeGlassSurfaces? = null
        private var scene: RenderNode? = null
        private var sampleAt: ((Int) -> Unit)? = null
        private var sampledTop = -1
        private var introLabel by mutableStateOf("")
        private var commentsLabel by mutableStateOf("")
        private var pageOffset by mutableStateOf<Float?>(null)
        private var selected by mutableStateOf("0")
        private var inputWidth by mutableIntStateOf(0)
        private var margin by mutableIntStateOf(0)
        private val barHeight = dp(HomeGlassSurfaces.CAPSULE_HEIGHT_DP)
        private var hidden = false
        private val first = strip.getChildAt(0)
        private val second = strip.getChildAt(1)
        private val count = if (countId > 0) second.findViewById<View>(countId) as? TextView else null
        private var previousCount: String? = null

        fun ready(): Boolean {
            if (!board.isShown || (!tabs.isShown && !(hidden && tabs.visibility == View.INVISIBLE)) || !input.isShown || !board.isAttachedToWindow ||
                board.parent !== tabs.parent || input.parent !== tabs.parent || strip.parent !== tabs ||
                board.width != width || board.height != height || board.left != 0 || board.top < 0 ||
                tabs.left != 0 || tabs.top != board.top || tabs.height != height || strip.childCount != 2 ||
                strip.left != 0 || tabs.scrollX != 0 || input.height < height * .6f ||
                input.top < board.top || input.bottom > board.bottom || input.width <= 0 || input.right >= width ||
                tabs.translationY != 0f) return false
            return strip.getChildAt(0) === first && strip.getChildAt(1) === second &&
                first.isClickable && second.isClickable && first.width > 0 && second.width > 0 &&
                first.left == 0 && first.right == second.left && input.left > width / 2 &&
                input.height > 0 && input.right > input.left &&
                intro.isAttachedToWindow && comments.isAttachedToWindow && count?.isAttachedToWindow != false &&
                intro.text.isNotBlank() && comments.text.isNotBlank()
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
                        // The retained pager node draws in its parent's coordinates.
                        // Record a new origin only when the native tab row moves.
                        sampleAt = { top ->
                            val canvas = beginRecording()
                            try {
                                canvas.drawColor(surface)
                                canvas.translate(bleed.toFloat(), (bleed - top).toFloat())
                                canvas.drawRenderNode(source)
                            } finally { endRecording() }
                        }
                    }
                }
            }
            align()
            val layer = HomeGlassSurfaces(activity, board, scene, dark, viewport.headerHeight) { backdrop -> Controls(backdrop, dark) }
            glass = layer
            layer.attach(after = tabs)
            layer.begin(null)
            layer.commit()
        }

        fun align(): Boolean {
            if (!ready() || !viewport.update()) return false
            if (sampledTop != board.top) {
                sampledTop = board.top
                sampleAt?.invoke(sampledTop)
            }
            pageOffset = pager.scrollX.takeIf { it > 0 && it < pager.width }?.toFloat()?.div(pager.width)
            val active = if (second.isSelected) "1" else "0"
            val current = count?.takeIf { it.isVisible }?.text?.toString().orEmpty()
            if (current != previousCount || active != selected) {
                selected = active
                previousCount = current
                introLabel = intro.text.toString()
                commentsLabel = "${comments.text} $current".trimEnd()
            }
            inputWidth = maxOf(barHeight, input.width)
            margin = width - input.right
            // Preserve Compose's two hit targets while matching the visible capsule.
            input.scaleY = barHeight.toFloat() / input.height
            input.scaleX = inputWidth.toFloat() / input.width
            input.translationY = board.top + (viewport.headerHeight - input.top - input.bottom) / 2f
            input.translationX = (input.width - inputWidth) / 2f
            return true
        }

        @Composable
        private fun Controls(backdrop: LayerBackdrop?, dark: Boolean) {
            val accent = remember(LocalConfiguration.current, dark) {
                ComposeColor(FloatingBarColors.selected(activity, config, dark))
            }
            val items = remember(introLabel, commentsLabel, selected, accent) {
                fun tab(key: String, label: String) = MiuixFloatingTabItem(key, label,
                    contentColor = if (key == selected) accent else ComposeColor.Unspecified)
                listOf(tab("0", introLabel), tab("1", commentsLabel))
            }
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
                    height = h, maximumWidth = 188.dp, backdrop = backdrop,
                    geometryOverride = FloatingNavigationGeometryOverride(),
                    pagerPosition = pageOffset, pagerAccent = accent
                )
                Spacer(Modifier.width(10.dp))
                SoftGlassSurface(Modifier.size(w, h).floatingNavigationShadow(shape, dark),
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
