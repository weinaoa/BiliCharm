/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ c733d97fc29b0e6f46a3675dce571381c0f7aa4e; package relocation; host geometry, badge colors and text-only tabs.
 */
package com.weinaoa.bilicharm.hypermodifier.ui.navigation

import com.weinaoa.bilicharm.hypermodifier.ui.base.feedback.DefaultClickFeedback
import androidx.compose.foundation.layout.wrapContentWidth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.DeadlinerGlassRecipes
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.GlassMaterialRecipe
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassSurface
import com.weinaoa.bilicharm.hypermodifier.ui.theme.LocalAdvancedMaterialBackdrop
import com.weinaoa.bilicharm.hypermodifier.ui.theme.LocalAdvancedMaterialSpec
import com.kyant.shapes.Capsule
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

@Immutable
data class MiuixFloatingTabItem(
    val key: String,
    val label: String,
    val selectedIcon: Painter? = null,
    val unselectedIcon: Painter? = selectedIcon,
    val enabled: Boolean = true,
    val iconScale: Float = 1f,
    /** Vertical correction for stacked icon-and-label docks. */
    val labelOffsetY: Dp = 0.dp,
    /** Keep bitmap/vector source colors instead of applying the bar's animated content tint. */
    val preserveOriginalIconColors: Boolean = false,
    /** Null hides the badge; an empty label draws the red-dot variant. */
    val badge: String? = null,
    val badgeColor: Color = Color.Unspecified,
    val badgeContentColor: Color = Color.Unspecified,
    /** Optional live renderer for sources such as an app-owned LottieAnimationView. */
    val iconContent: (@Composable (selected: Boolean, tint: Color) -> Unit)? = null,
    /** Override the shared foreground for both the icon and its label. */
    val contentColor: Color = Color.Unspecified,
    val actionButton: Boolean = false,
    val showLabel: Boolean = true,
)

enum class MiuixFloatingTabLayout {
    Horizontal,
    Stacked,
}

object MiuixFloatingTabBarDefaults {
    val Height = 54.dp
    // 6dp content padding - 3dp indicator overflow = the same 3dp visible edge as top/bottom.
    val HorizontalContentPadding = 6.dp
    val VerticalContentPadding = 3.dp
    val IndicatorHorizontalOverflow = 3.dp
    val MaximumWidth = 380.dp
    // Matches the component used by MyHyperModifier (80dp per stacked tab, 380dp panel cap).
    val MaximumStackedItemWidth = 80.dp
    // 26dp icon + 5dp gap + ~49dp label + 24dp breathing room.
    val MaximumHorizontalItemWidth = 104.dp

    fun maximumWidth(itemCount: Int, layout: MiuixFloatingTabLayout) = when (layout) {
        MiuixFloatingTabLayout.Stacked -> minOf(MaximumWidth, MaximumStackedItemWidth * itemCount)
        MiuixFloatingTabLayout.Horizontal -> MaximumHorizontalItemWidth * itemCount + HorizontalContentPadding * 2
    }
    val MaximumItemWidth = MaximumStackedItemWidth
    val TabIconSize = 26.dp
    val DetachedIconSize = 28.dp

    val ContainerShape: Shape = Capsule()
    val IndicatorShape: Shape = Capsule()
}

/**
 * Deadliner's compact floating bottom tab bar for the MIUIX design system. A caller that enables
 * advanced material should register its content with a [LayerBackdrop] and either pass that
 * backdrop here or provide it through [LocalAdvancedMaterialBackdrop].
 */
@Composable
fun MiuixFloatingTabBar(
    items: List<MiuixFloatingTabItem>,
    selectedKey: String,
    onItemSelected: (MiuixFloatingTabItem) -> Unit,
    modifier: Modifier = Modifier,
    layout: MiuixFloatingTabLayout = MiuixFloatingTabLayout.Horizontal,
    selectionVisible: Boolean = true,
    backdrop: LayerBackdrop? = LocalAdvancedMaterialBackdrop.current,
    recipe: GlassMaterialRecipe? = null,
    tint: Color? = null,
    /** Use the full parent width instead of compact panel/item width caps. */
    fillAvailableWidth: Boolean = false,
    shadowVisible: Boolean = true,
    /** Optional compact cap for hosts that otherwise inherit a wide native pane. */
    maximumWidth: Dp? = null,
    height: Dp = MiuixFloatingTabBarDefaults.Height,
    /** Stable target key used by per-bottom-bar geometry overrides. */
    geometryKey: String? = null,
    /** Host composition already applied geometry to a multi-surface toolbar. */
    geometryOverride: FloatingNavigationGeometryOverride? = null,
    // Native pager owns intermediate frames, including reversals and cancelled swipes.
    pagerPosition: Float? = null,
    pagerAccent: Color = Color.Unspecified,
) {
    if (items.isEmpty()) return

    val selectedIndex = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val advancedMaterial = LocalAdvancedMaterialSpec.current
    val themedContentColor = MiuixTheme.colorScheme.onSurfaceContainer
    val isDark = themedContentColor.luminance() > 0.5f
    val contentColor = if (isDark) Color.White else Color.Black
    val motion = remember { FloatingTabMotionState(selectedIndex) }
    val panelReturnOffset = remember { Animatable(0f) }
    var directPanelDragOffset: Float? by remember { mutableStateOf(null) }
    val motionScope = rememberCoroutineScope()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val geometry = geometryOverride ?: MiuixFloatingTabBarGeometry.resolve(geometryKey)
    val geometryLeftMargin = geometry.leftMarginDp.dp
    val resolvedHeight = geometry.heightDp?.dp ?: height
    val resolvedMaximumWidth =
        geometry.maximumWidthDp?.dp
            ?: maximumWidth
            ?: MiuixFloatingTabBarDefaults.maximumWidth(items.size, layout)
    val effectiveFillAvailableWidth =
        fillAvailableWidth && geometry.maximumWidthDp == null

    LaunchedEffect(selectedIndex, pagerPosition) {
        if (pagerPosition != null) motion.position.snapTo(pagerPosition)
        else if (pagerAccent != Color.Unspecified) motion.settleTo(selectedIndex)
        else motion.syncExternalSelection(selectedIndex)
    }

    val indicatorPressScale by animateFloatAsState(
        targetValue = if (motion.isPressed) FloatingTabMotionDefaults.PressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floating_tab_indicator_press_scale",
    )
    val selectionAlpha by animateFloatAsState(
        targetValue = if (selectionVisible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "floating_tab_selection_visibility",
    )

    BoxWithConstraints(
        modifier = modifier
            .padding(start = geometryLeftMargin)
            .then(if (effectiveFillAvailableWidth) Modifier
                else Modifier.wrapContentWidth().widthIn(
                max = resolvedMaximumWidth,
            ))
            .fillMaxWidth()
            .height(resolvedHeight),
    ) {
        val density = LocalDensity.current
        val panelDragFraction = floatingTabPanelDragFraction(
            dragOffsetPx = directPanelDragOffset ?: panelReturnOffset.value,
            panelWidthPx = constraints.maxWidth.toFloat(),
        )
        val panelOffsetPx = with(density) {
            FloatingTabMotionDefaults.MaximumPanelOffsetDp.dp.toPx()
        } * sign(panelDragFraction) * EaseOut.transform(abs(panelDragFraction))
        val stretch by animateFloatAsState(
            targetValue = floatingTabStretch(
                velocityPxPerSecond = motion.velocityPxPerSecond,
                tabWidthPx = constraints.maxWidth.toFloat() / items.size,
            ),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessHigh,
            ),
            label = "floating_tab_indicator_velocity_stretch",
        )
        val shadowModifier = if (shadowVisible) {
            Modifier.floatingNavigationShadow(
                shape = MiuixFloatingTabBarDefaults.ContainerShape,
                isDark = isDark,
            )
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(panelOffsetPx.roundToInt(), 0) }
                .then(shadowModifier),
        ) {
            SoftGlassSurface(
                modifier = Modifier.fillMaxSize(),
                shape = MiuixFloatingTabBarDefaults.ContainerShape,
                recipe = recipe
                    ?: DeadlinerGlassRecipes.floatingNavigation(advancedMaterial.fineTuning),
                tint = tint,
                backdrop = backdrop,
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = MiuixFloatingTabBarDefaults.HorizontalContentPadding,
                            vertical = MiuixFloatingTabBarDefaults.VerticalContentPadding,
                        ),
                ) {
                    val itemWidth = maxWidth / items.size
                    val itemWidthPx = with(density) { itemWidth.toPx() }
                    val indicatorColor = if (isDark) {
                        Color.White.copy(alpha = 0.13f)
                    } else {
                        Color.Black.copy(alpha = 0.075f)
                    }
                    val transformOriginX = floatingTabTransformOriginX(
                        velocityPxPerSecond = motion.velocityPxPerSecond,
                        stretch = stretch,
                    )

                    Box(
                        modifier = Modifier
                            .offset(
                                x = itemWidth * (pagerPosition ?: motion.visualPosition) -
                                    MiuixFloatingTabBarDefaults.IndicatorHorizontalOverflow,
                            )
                            .width(
                                itemWidth +
                                    MiuixFloatingTabBarDefaults.IndicatorHorizontalOverflow * 2,
                            )
                            .fillMaxHeight()
                            .graphicsLayer {
                                alpha = selectionAlpha
                                scaleX = indicatorPressScale * (1f + stretch)
                                scaleY = indicatorPressScale
                                transformOrigin = TransformOrigin(transformOriginX, 0.5f)
                            }
                            .clip(MiuixFloatingTabBarDefaults.IndicatorShape)
                            .background(indicatorColor),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(items, itemWidthPx, isLtr, selectionVisible) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (!selectionVisible) return@awaitEachGesture
                                    val indicatorStartPx = if (isLtr) {
                                        motion.visualPosition * itemWidthPx
                                    } else {
                                        (items.lastIndex - motion.visualPosition) * itemWidthPx
                                    }
                                    if (down.position.x !in indicatorStartPx..(indicatorStartPx + itemWidthPx)) {
                                        return@awaitEachGesture
                                    }

                                    motion.press()
                                    val downX = down.position.x
                                    val startPosition = motion.visualPosition
                                    val velocityTracker = VelocityTracker()
                                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                                    var dragging = false
                                    var cancelled = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null) {
                                            cancelled = true
                                            break
                                        }
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val totalDragPx = change.position.x - downX
                                        if (!dragging && abs(totalDragPx) > viewConfiguration.touchSlop) {
                                            dragging = true
                                            motion.startDrag()
                                        }
                                        if (dragging) {
                                            change.consume()
                                            directPanelDragOffset = totalDragPx
                                            val physicalVelocity = velocityTracker.calculateVelocity().x
                                            val logicalDirection = if (isLtr) 1f else -1f
                                            motion.dragTo(
                                                positionInTabs = startPosition +
                                                    totalDragPx / itemWidthPx * logicalDirection,
                                                tabCount = items.size,
                                                velocityPxPerSecond = physicalVelocity,
                                            )
                                        }
                                        if (!change.pressed) break
                                    }

                                    if (dragging && !cancelled) {
                                        val targetIndex = resolveFloatingTabTarget(
                                            position = motion.visualPosition,
                                            tabCount = items.size,
                                            enabledIndices = items.indices.filter { items[it].enabled },
                                        )
                                        motion.finishGesture(targetIndex)
                                        motionScope.launch { motion.settleTo(targetIndex) }
                                        onItemSelected(items[targetIndex])
                                    } else {
                                        motion.cancelGesture()
                                        if (cancelled) {
                                            motionScope.launch { motion.settleTo(selectedIndex) }
                                        }
                                    }
                                    val releasedPanelOffset = directPanelDragOffset ?: 0f
                                    motionScope.launch {
                                        panelReturnOffset.snapTo(releasedPanelOffset)
                                        directPanelDragOffset = null
                                        panelReturnOffset.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium,
                                                visibilityThreshold = 0.5f,
                                            ),
                                        )
                                    }
                                }
                            }
                            .selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items.forEachIndexed { index, item ->
                            val selected = selectionVisible && index == selectedIndex
                            FloatingTabItemContent(
                                item = item,
                                selected = selected,
                                pagerColor = if (pagerAccent == Color.Unspecified) null else
                                    androidx.compose.ui.graphics.lerp(contentColor, pagerAccent,
                                        (1f - kotlin.math.abs(index - (pagerPosition ?: motion.visualPosition))).coerceIn(0f, 1f)),
                                contentColor = contentColor,
                                layout = layout,
                                onClick = { onItemSelected(item) },
                                modifier = Modifier
                                    .width(itemWidth)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingTabItemContent(
    item: MiuixFloatingTabItem,
    selected: Boolean,
    pagerColor: Color?,
    contentColor: Color,
    layout: MiuixFloatingTabLayout,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foreground = if (item.contentColor == Color.Unspecified) contentColor else item.contentColor
    val targetColor = if (item.enabled) foreground else foreground.copy(alpha = 0.22f)
    val animatedContentColor by animateColorAsState(
        targetValue = targetColor,
        label = "floating_tab_content_color",
    )
    val interactionSource = remember { MutableInteractionSource() }
    // The detail actions share one capsule. Keep feedback on the glyph so
    // the narrow hit rectangle never paints a second pill behind the count.
    val pressScale = if (item.actionButton) {
        val pressed by interactionSource.collectIsPressedAsState()
        animateFloatAsState(
            targetValue = if (pressed) 0.90f else 1f,
            animationSpec = androidx.compose.animation.core.tween(if (pressed) 65 else 130),
            label = "detail_action_press",
        )
    } else null
    val itemModifier = modifier
        .clip(MiuixFloatingTabBarDefaults.IndicatorShape)
        // Injected Compose runs against the host app's resource table. `selectable` emits
        // module-owned resolution strings and can crash third-party apps when accessibility
        // traverses the bar. Keep selection visual and expose only the host-safe click action.
        .clickable(
            enabled = item.enabled,
            interactionSource = interactionSource,
            // The selected capsule owns its press animation; avoid a second Sink transform.
            indication = if (selected || item.actionButton) null else DefaultClickFeedback,
            onClick = onClick,
        )
    val icon: @Composable () -> Unit = {
        Box {
            val iconModifier = Modifier
                .size(MiuixFloatingTabBarDefaults.TabIconSize)
                .graphicsLayer {
                    val itemScale = item.iconScale.coerceIn(0.75f, 1.25f) * (pressScale?.value ?: 1f)
                    scaleX = itemScale
                    scaleY = itemScale
                }
            val iconTint = if (item.preserveOriginalIconColors) {
                Color.Unspecified
            } else {
                animatedContentColor
            }
            val liveIcon = item.iconContent
            if (liveIcon != null) {
                Box(modifier = iconModifier, contentAlignment = Alignment.Center) {
                    liveIcon(selected, iconTint)
                }
            } else {
                AnimatedContent(
                    modifier = iconModifier,
                    targetState = selected,
                    transitionSpec = {
                        (fadeIn() + scaleIn(initialScale = 0.88f))
                            .togetherWith(fadeOut() + scaleOut(targetScale = 1.06f))
                    },
                    label = "floating_tab_icon",
                ) { isSelected ->
                    Icon(
                        painter = (if (isSelected) item.selectedIcon else item.unselectedIcon) ?: return@AnimatedContent,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            item.badge?.let { label ->
                FloatingTabBadge(
                    label = label,
                    background = item.badgeColor,
                    foreground = item.badgeContentColor,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-3).dp),
                )
            }
        }
    }
    val label: @Composable () -> Unit = {
        Text(
            text = item.label,
            modifier = if (layout == MiuixFloatingTabLayout.Stacked) {
                Modifier.offset(y = item.labelOffsetY)
            } else {
                Modifier
            },
            color = pagerColor ?: animatedContentColor,
            style = when (layout) {
                MiuixFloatingTabLayout.Horizontal -> if (item.selectedIcon == null) MaterialTheme.typography.bodyMedium
                    else MaterialTheme.typography.labelMedium
                MiuixFloatingTabLayout.Stacked -> MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                )
            },
            fontWeight = if (item.selectedIcon == null) {
                if (selected) FontWeight.Medium else FontWeight.Normal
            } else if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    when (layout) {
        MiuixFloatingTabLayout.Horizontal -> Row(
            modifier = itemModifier.padding(horizontal = if (item.selectedIcon == null) 2.dp else 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.selectedIcon != null || item.iconContent != null) {
                icon()
                Spacer(modifier = Modifier.width(5.dp))
            }
            label()
        }

        MiuixFloatingTabLayout.Stacked -> Column(
            modifier = itemModifier.then(if (item.showLabel) Modifier else Modifier.semantics { contentDescription = item.label })
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            icon()
            if (item.showLabel) label()
        }
    }
}

@Composable
internal fun FloatingTabBadge(
    label: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
) {
    val shape = MiuixFloatingTabBarDefaults.IndicatorShape
    val fill = if (background == Color.Unspecified) MaterialTheme.colorScheme.error else background
    if (label.isEmpty()) {
        Box(
            modifier = modifier
                .size(8.dp)
                .clip(shape)
                .background(fill),
        )
        return
    }

    Box(
        modifier = modifier
            .heightIn(min = 15.dp)
            .widthIn(min = 15.dp)
            .clip(shape)
            .background(fill)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (foreground == Color.Unspecified) MaterialTheme.colorScheme.onError else foreground,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
