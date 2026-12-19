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
import androidx.compose.foundation.layout.*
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
    private val surfaceHeight get() = fixedHeight ?: plane.height
    private val owner = InjectedViewTreeOwner()
    private val compose = ComposeView(injectedComposeContext(activity))
    private val root = object : FrameLayout(activity) {
        override fun dispatchTouchEvent(ev: MotionEvent) = controls != null && super.dispatchTouchEvent(ev)
    }
    private val pending = ArrayList<Rect>()
    private var rects by mutableStateOf(emptyList<Rect>())
    private var origin by mutableStateOf(IntOffset.Zero)
    private val position = IntArray(2)
    private val child = IntArray(2)

    fun attach(after: View = plane) {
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
            container.addView(root, index, FrameLayout.LayoutParams(-1, surfaceHeight))
        } else {
            // Let the host supply its own ConstraintLayout.LayoutParams.
            container.addView(root, index)
            root.layoutParams = root.layoutParams.apply { width = plane.width; height = surfaceHeight }
        }
    }

    fun hide() {
        root.alpha = 0f
    }

    fun begin(sceneOrigin: IntArray?, toolbar: View? = null) {
        if (root.layoutParams.height != surfaceHeight && surfaceHeight > 0) {
            root.layoutParams = root.layoutParams.apply { height = surfaceHeight }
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

    fun control(view: View, circle: Boolean) {
        if (!view.isShown || view.width <= 0 || view.height <= 0) return
        view.getLocationInWindow(child)
        val x = child[0] - position[0]
        val y = child[1] - position[1]
        if (circle) {
            val r = (minOf(view.width, view.height) * .42f).toInt()
            val cx = x + view.width / 2
            val cy = y + view.height / 2
            add(cx - r, cy - r, cx + r, cy + r)
        } else add(x, y, x + view.width, y + view.height)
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
                                    backdrop = backdrop.takeIf { scene != null }) {}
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
        owner.dispose()
    }
}
