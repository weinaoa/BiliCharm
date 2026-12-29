// SPDX-License-Identifier: GPL-3.0-only
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.weinaoa.bilicharm.hypermodifier.runtime.InjectedViewTreeOwner
import com.weinaoa.bilicharm.hypermodifier.runtime.NativeGpuBackdrop
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassIconButton
import kotlin.math.roundToInt

private val BackToTopIcon by lazy {
    ImageVector.Builder("BackToTop", 22.dp, 22.dp, 22f, 22f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
            moveTo(4f, 3f)
            lineTo(18f, 3f)
            moveTo(4.5f, 13.5f)
            lineTo(11f, 7f)
            lineTo(17.5f, 13.5f)
            moveTo(11f, 7f)
            lineTo(11f, 20f)
        }
    }.build()
}

/** Neutral HyperModifier icon control with the same backdrop as the floating navigation. */
@RequiresApi(33)
internal class BackToTopOverlay(
    activity: Activity, private val decor: FrameLayout, val config: Config, click: () -> Unit
) {
    private val owner = InjectedViewTreeOwner()
    private val root = GlassTouchFrame(activity)
    private val compose = ComposeView(injectedComposeContext(activity))
    private val density = activity.resources.displayMetrics.density
    private val params = SoftGlassParameters.from(config)
    private val effects = config.b("HOME_FLOATING_GLASS_EFFECTS")
    private val scene = if (effects) decor.findViewById<View>(android.R.id.content)?.let {
        NativeGpuBackdrop.create(it, compose, isolateCrop = true)
    } else null
    private val key = NavigationBarGeometryTargets.HOME
    private val height = params.geometryFor(key).heightDp.takeIf { it > 0 } ?: NavigationHostMetrics.defaultHeight
    private fun px(dp: Float) = (dp * density).roundToInt()
    var shown = false
        private set
    private var returning by mutableStateOf(false)

    init {
        SoftGlassRuntime.update(config)
        val dark = runCatching {
            Reflector.callStaticMethod(Class.forName("com.bilibili.lib.ui.util.MultipleThemeUtils", false,
                activity.classLoader), "isNightTheme", activity) == true
        }.getOrElse { activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        val label = SettingsText.text("回顶", config.s("APP_LANGUAGE"))
        val returnLabel = SettingsText.text("返回刚才位置", config.s("APP_LANGUAGE"))
        root.addView(compose, FrameLayout.LayoutParams(-1, -1))
        compose.setViewTreeLifecycleOwner(owner)
        compose.setViewTreeViewModelStoreOwner(owner)
        compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setParentCompositionContext(compose.createLifecycleAwareWindowRecomposer(lifecycle = owner.lifecycle))
        compose.setContent {
            HyperModifierNavigationHost(dark, effects, key, NavigationHostInsets(), scene) { backdrop, bounds, bar ->
                SoftGlassIconButton(
                    onClick = click, size = minOf(44.dp, bar), backdrop = backdrop,
                    modifier = bounds.onGloballyPositioned { item ->
                        val pos = item.positionInRoot()
                        val rect = Rect(0, 0, item.size.width, item.size.height)
                        rect.offset(pos.x.roundToInt(), pos.y.roundToInt())
                        GlassTouchRegions.publishLocal(compose, "top", rect)
                    }.semantics { contentDescription = if (returning) returnLabel else label }
                ) {
                    Icon(BackToTopIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.rotate(if (returning) 180f else 0f))
                }
            }
        }
        root.alpha = 0f
        root.scaleX = .75f
        root.scaleY = .75f
    }

    fun hit(event: MotionEvent) = shown && GlassTouchRegions.regions(root).any {
        insideGlassCapsule(event.rawX - it.left, event.rawY - it.top, it.width(), it.height())
    }

    fun show(returning: Boolean = false) {
        this.returning = returning
        if (shown) return
        val insets = decor.rootWindowInsets ?: return
        val safe = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val bottom = maxOf(safe.bottom, insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
        val w = px(84f)
        val h = NavigationHostMetrics.height(height, 0, params.lift, density)
        val room = decor.height - h - bottom - px(maxOf(56f, height) + 8f)
        if (room < safe.top || decor.width < w + safe.left + safe.right) return
        val lp = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.START)
        lp.marginStart = if (decor.layoutDirection == View.LAYOUT_DIRECTION_RTL)
            BackToTop.position(safe.right, decor.width - w - safe.left, 100 - config.n(BackToTop.X))
        else BackToTop.position(safe.left, decor.width - w - safe.right, config.n(BackToTop.X))
        lp.topMargin = BackToTop.position(room, safe.top, config.n(BackToTop.Y))
        if (root.parent == null) decor.addView(root, lp) else root.layoutParams = lp
        root.animate().cancel()
        shown = true
        root.visibility = View.VISIBLE
        root.interactive = true
        scene?.setActive(true)
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(155).start()
    }

    fun hide() {
        if (!shown) return
        shown = false
        root.interactive = false
        root.animate().cancel()
        root.animate().alpha(0f).scaleX(.75f).scaleY(.75f).setDuration(120).withEndAction {
            root.visibility = View.INVISIBLE
            scene?.setActive(false)
        }.start()
    }

    fun release() {
        root.animate().cancel()
        scene?.dispose()
        GlassTouchRegions.clear(compose)
        compose.disposeComposition()
        (root.parent as? ViewGroup)?.removeView(root)
        owner.dispose()
    }
}
