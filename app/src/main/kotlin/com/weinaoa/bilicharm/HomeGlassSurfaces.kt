// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Rect
import android.graphics.RenderNode
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.FloatingTabMotionState
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.DeadlinerGlassRecipes
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassSurface
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarDefaults
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.floatingNavigationShadow
import com.weinaoa.bilicharm.hypermodifier.ui.theme.LocalAdvancedMaterialSpec
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared HyperModifier material for native home surfaces and the interactive video header. */
@RequiresApi(33)
internal class HomeGlassSurfaces(
    activity: Activity, private val plane: View, private val scene: RenderNode?, private val dark: Boolean,
    private val fixedHeight: Int? = null,
    private val controls: (@Composable (LayerBackdrop?) -> Unit)? = null
) {
    companion object {
        const val CAPSULE_HEIGHT_DP = 40
        const val CHANNEL_ROW_DP = CAPSULE_HEIGHT_DP + 4
    }

    private val surfaceHeight get() = fixedHeight ?: plane.height
    // Keep the interactive row and backdrop at their original size. Only the
    // drawing host extends below the row to accommodate the navigation shadow.
    private val shadowSpace = (28 * plane.resources.displayMetrics.density).roundToInt()
    private val hostHeight get() = surfaceHeight + shadowSpace
    private var clippedParent: ViewGroup? = null
    private var raisedRow: ViewGroup? = null
    private val owner = InjectedViewTreeOwner()
    private val compose = ComposeView(injectedComposeContext(activity))
    private val root = object : FrameLayout(activity) {
        init {
            clipChildren = false
            clipToPadding = false
            setPadding(0, 0, 0, shadowSpace)
        }
        override fun dispatchTouchEvent(ev: MotionEvent) = controls != null && super.dispatchTouchEvent(ev)
    }
    // Channel cells have different native widths and scroll beneath a stationary lens.
    // Animate in tab units like the bottom bar, then map into the current native strip.
    private data class Channel(
        val cells: List<IntRange>, val selected: Int, val color: Int, val offset: Int, val end: Int,
        val scroll: Float?, val tint: (Float) -> Unit
    )
    private var channel by mutableStateOf<Channel?>(null)

    fun selectChannel(cells: List<IntRange>, selected: Int, color: Int, row: View, end: Int,
                      scroll: Float?, tint: (Float) -> Unit) {
        val lens = pending.firstOrNull() ?: return
        row.getLocationInWindow(child)
        channel = if (selected in cells.indices) Channel(cells, selected, color,
            child[0] - position[0] - lens.left, end - lens.left, scroll, tint) else null
    }

    @Composable
    private fun ChannelIndicator(value: Channel) {
        val motion = remember(value.cells) { FloatingTabMotionState(value.selected) }
        LaunchedEffect(motion, value.selected, value.scroll) {
            if (value.scroll != null) motion.dragTo(value.scroll, value.cells.size, 0f)
            else motion.settleTo(value.selected)
        }
        Box(Modifier.fillMaxSize().drawWithContent {
            clipRect(right = value.end.toFloat()) { this@drawWithContent.drawContent() }
        }) {
            Box(Modifier.layout { measurable, constraints ->
                val position = (value.scroll ?: motion.visualPosition).coerceIn(0f, value.cells.lastIndex.toFloat())
                val index = position.toInt()
                val first = value.cells[index]
                val next = value.cells.getOrNull(index + 1) ?: first
                val fraction = position - index
                val gap = MiuixFloatingTabBarDefaults.VerticalContentPadding.roundToPx()
                val start = first.first + ((next.first - first.first) * fraction).roundToInt() + gap
                val end = first.last + ((next.last - first.last) * fraction).roundToInt() - gap
                val pill = measurable.measure(Constraints.fixed(
                    (end - start).coerceAtLeast(0), (constraints.maxHeight - gap * 2).coerceAtLeast(0)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    pill.place(value.offset + start, gap)
                    value.tint(position)
                }
            }.background(Color(value.color), MiuixFloatingTabBarDefaults.IndicatorShape))
        }
    }

    private val pending = ArrayList<Rect>()
    private var rects by mutableStateOf(emptyList<Rect>())
    private var origin by mutableStateOf(IntOffset.Zero)
    private val position = IntArray(2)
    private val child = IntArray(2)

    fun attach(after: View = plane, pager: ViewGroup? = null) {
        val container = plane.parent as ViewGroup
        if (controls == null) root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        root.addView(compose, FrameLayout.LayoutParams(-1, -1))
        compose.setViewTreeLifecycleOwner(owner)
        compose.setViewTreeViewModelStoreOwner(owner)
        compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setParentCompositionContext(compose.createLifecycleAwareWindowRecomposer(lifecycle = owner.lifecycle))
        compose.setContent { Surfaces() }
        val index = container.indexOfChild(after) + 1
        if (container is FrameLayout) {
            // A negative margin keeps the shadow out of the native row measurement.
            container.addView(root, index, FrameLayout.LayoutParams(-1, hostHeight).apply {
                bottomMargin = -shadowSpace
            })
            val parent = container.parent as? ViewGroup
            // The home pager is drawn after the channel row. Let only the shadow
            // overlap it; the original row bounds and native hit targets stay put.
            if (parent != null && pager != null && pager.parent === parent &&
                pager.top == container.bottom && container.z == 0f && pager.z == 0f) {
                if (parent.clipChildren) {
                    clippedParent = parent
                    parent.clipChildren = false
                }
                if (parent.indexOfChild(container) < parent.indexOfChild(pager)) {
                    raisedRow = container
                    container.translationZ = 0.01f
                }
            }
        } else {
            // Let the host supply its own ConstraintLayout.LayoutParams.
            container.addView(root, index)
            root.layoutParams = root.layoutParams.apply {
                width = plane.width
                height = hostHeight
                // The native video tabs can move below an in-player promotion.
                Reflector.findField(javaClass, "topToTop").setInt(this, after.id)
            }
        }
    }

    fun hide() {
        root.alpha = 0f
    }

    fun begin(sceneOrigin: IntArray?, toolbar: View? = null) {
        if (root.layoutParams.height != hostHeight && surfaceHeight > 0) {
            root.layoutParams = root.layoutParams.apply { height = hostHeight }
        }
        pending.clear()
        plane.getLocationInWindow(position)
        if (toolbar != null && toolbar.height > 0) {
            // The toolbar fades independently of the native artwork as the app bar collapses.
            val reveal = (1f + position[1].toFloat() / toolbar.height).coerceIn(0f, 1f)
            root.alpha = minOf(toolbar.alpha, reveal)
        }
        if (sceneOrigin != null) origin = IntOffset(sceneOrigin[0] - position[0], sceneOrigin[1] - position[1])
    }

    fun control(view: View, circle: Boolean, height: Int) {
        if (!view.isShown || view.width <= 0 || view.height <= 0) return
        view.getLocationInWindow(child)
        val width = if (circle) height else view.width
        val x = child[0] - position[0] + (view.width - width) / 2
        val y = child[1] - position[1] + (view.height - height) / 2
        add(x, y, x + width, y + height)
    }

    fun add(left: Int, top: Int, right: Int, bottom: Int) {
        if (right > left && bottom > top) pending.add(Rect(left, top, right, bottom))
    }

    fun commit() {
        if (rects != pending) rects = pending.toList()
    }

    @Composable
    private fun Surfaces() {
        val colors = remember { MhmPresetColors.material(dark) }
        val miuix = remember { MhmPresetColors.miuix(colors, dark) }
        val spec = navigationGlassMaterial()
        val resolved = remember(spec) { if (scene != null) spec else spec.copy(enabled = false) }
        val backdrop = rememberLayerBackdrop()
        val density = LocalDensity.current.density
        MaterialTheme(colorScheme = colors) {
            MiuixTheme(colors = miuix) {
                CompositionLocalProvider(LocalAdvancedMaterialSpec provides resolved) {
                    Box(Modifier.fillMaxSize()) {
                        if (scene != null) {
                            // The video scene has symmetric sampling margins. requiredSize
                            // already centers its crop on the control row.
                            val yOffset = if (fixedHeight == null) (scene.height - surfaceHeight) / 2 else 0
                            Box(Modifier.offset { IntOffset(origin.x, origin.y + yOffset) }.graphicsLayer(alpha = .001f)
                                .requiredSize((scene.width / density).dp, (scene.height / density).dp)
                                .layerBackdrop(backdrop).drawWithContent {
                                    drawIntoCanvas {
                                        if (it.nativeCanvas.isHardwareAccelerated && scene.hasDisplayList())
                                            it.nativeCanvas.drawRenderNode(scene)
                                    }
                                })
                        }
                        controls?.invoke(backdrop.takeIf { scene != null })
                        val shape = MiuixFloatingTabBarDefaults.ContainerShape
                        // Native search reveal changes geometry every frame. Only adding or
                        // removing a lens requires recomposition, not moving or resizing it.
                        val count by remember { derivedStateOf { rects.size } }
                        repeat(count) { index ->
                            Box(Modifier.layout { measurable, constraints ->
                                val rect = rects.getOrNull(index)
                                val child = measurable.measure(Constraints.fixed(
                                    rect?.width() ?: 0, rect?.height() ?: 0))
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    if (rect != null) child.place(rect.left, rect.top)
                                }
                            }
                                .floatingNavigationShadow(shape, dark)) {
                                SoftGlassSurface(Modifier.fillMaxSize(), shape = shape,
                                    recipe = DeadlinerGlassRecipes.floatingNavigation(resolved.fineTuning),
                                    backdrop = backdrop.takeIf { scene != null }) {
                                    if (index == 0) channel?.let { ChannelIndicator(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun dispose() {
        compose.disposeComposition()
        (root.parent as? ViewGroup)?.removeView(root)
        raisedRow?.let { if (it.translationZ == 0.01f) it.translationZ = 0f }
        raisedRow = null
        clippedParent?.clipChildren = true
        clippedParent = null
        owner.dispose()
    }
}
