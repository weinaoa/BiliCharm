/* SPDX-License-Identifier: GPL-3.0-only
 * Navigation composition from AritxOnly/HyperModifier c733d97fc29b0e6f46a3675dce571381c0f7aa4e,
 * NativeViewBottomBarNavigation.kt: native theme/backdrop acquisition is supplied by the host.
 */
package com.weinaoa.bilicharm

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarDefaults
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarGeometry
import com.weinaoa.bilicharm.hypermodifier.ui.theme.LocalAdvancedMaterialSpec
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Window insets are host data; all three bars use the same upstream composition. */
internal data class NavigationHostInsets(val left: Int=0,val right: Int=0,val bottom: Int=0)

@androidx.annotation.RequiresApi(33)
@Composable
internal fun HyperModifierNavigationHost(
    dark: Boolean,effects: Boolean,targetKey: String,insets: NavigationHostInsets,scene: NativeGpuBackdrop?,
    onDrawable: (() -> Unit)? = null,
    content: @Composable BoxScope.(LayerBackdrop?,Modifier,Dp)->Unit,
) {
    val materialColors=remember(dark) { MhmPresetColors.material(dark) }
    val miuixColors=remember(dark,materialColors) { MhmPresetColors.miuix(materialColors,dark) }
    val backdrop=rememberLayerBackdrop()
    var nativeBounds by remember { mutableStateOf<ViewBackdropBounds?>(null) }
    var requestedBounds by remember { mutableStateOf<ViewBackdropBounds?>(null) }
    val glass=navigationGlassMaterial()
    val resolved=remember(glass,effects) { if(effects) glass else glass.copy(enabled=false) }
    val geometry=MiuixFloatingTabBarGeometry.resolve(targetKey)
    val height=geometry.heightDp?.dp ?: MiuixFloatingTabBarDefaults.Height
    val lift=NavigationGlassRuntime.lift.dp
    val density=LocalDensity.current
    val hostView=LocalView.current
    val location = remember(hostView) { IntArray(2) }
    fun bindBounds(local: ViewBackdropBounds) {
        // The native overlay slides without a Compose layout pass. Resolve its current
        // window position even when the capsule itself did not move within the host.
        hostView.getLocationInWindow(location)
        val left = local.left + location[0]
        val top = local.top + location[1]
        val previous = nativeBounds
        val windowBounds = if (previous != null && previous.left == left && previous.top == top &&
            previous.width == local.width && previous.height == local.height) previous
        else local.copy(left = left, top = top)
        scene?.setBounds(windowBounds)
        nativeBounds = windowBounds
    }
    DisposableEffect(hostView, scene) {
        val listener = android.view.ViewTreeObserver.OnPreDrawListener {
            if (scene != null && hostView.isShown) requestedBounds?.let(::bindBounds)
            true
        }
        val observer = hostView.viewTreeObserver
        observer.addOnPreDrawListener(listener)
        onDispose {
            (if (observer.isAlive) observer else hostView.viewTreeObserver).removeOnPreDrawListener(listener)
        }
    }
    MaterialTheme(colorScheme=materialColors) {
        MiuixTheme(colors=miuixColors) {
            CompositionLocalProvider(LocalAdvancedMaterialSpec provides resolved) {
                // The first composition has no crop yet. Let placement publish it, but
                // don't paint the fallback tint and shadow for this measurement pass.
                // Capture the same snapshot as the material, not a newer draw-time value.
                val target = nativeBounds
                val measuringGlass = resolved.textureBlurEnabled && scene != null && target == null
                if (!measuringGlass && onDrawable != null) SideEffect(onDrawable)
                val host = if (measuringGlass) Modifier.drawWithContent { } else Modifier
                Box(host.fillMaxWidth()
                    .padding(start=maxOf(16.dp,with(density) { insets.left.toDp() }),
                        end=maxOf(16.dp,with(density) { insets.right.toDp() }),
                        top=NavigationHostMetrics.SHADOW_TOP_DP.dp,
                        bottom=with(density) { insets.bottom.toDp() }+NavigationHostMetrics.BOTTOM_GAP_DP.dp+lift)
                    .height(height),contentAlignment=Alignment.Center) {
                    scene?.let { NativeGpuBackdropLayer(it,backdrop,target) }
                    val boundsModifier=Modifier.onGloballyPositioned { coordinates ->
                        val at=coordinates.positionInRoot()
                        val bounds=ViewBackdropBounds(at.x.roundToInt(),at.y.roundToInt(),coordinates.size.width,coordinates.size.height)
                        requestedBounds=bounds;bindBounds(bounds)
                    }
                    content(backdrop.takeIf { scene?.geometry!=null },boundsModifier,height)
                }
            }
        }
    }
}
