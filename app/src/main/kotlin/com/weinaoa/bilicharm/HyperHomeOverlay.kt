/* SPDX-License-Identifier: GPL-3.0-only
 * Host boundary for the unmodified HyperModifier navigation/material components.
 * Dock composition follows NativeViewBottomBarNavigation.kt @ c733d97fc29b0e6f46a3675dce571381c0f7aa4e.
 */
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Rect
import android.view.*
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassFloatingActionButton
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@androidx.annotation.RequiresApi(33)
internal class HyperHomeOverlay(private val activity: Activity) {
    private data class RenderState(val items: List<SoftDockItem> = emptyList(), val action: SoftDockItem? = null,
        val dark: Boolean = false, val config: Config = Config())
    private val decor = activity.window.decorView as ViewGroup
    private val owner = InjectedViewTreeOwner()
    private val nativeIcons = NativeTabIconSnapshotter(activity.resources,activity.theme,includeMonochrome=false)
    private val defaultIcons = BilibiliDefaultIcons(activity)
    private val compose = ComposeView(injectedComposeContext(activity))
    private var state by mutableStateOf(RenderState())
    private var safe by mutableIntStateOf(0)
    private var lift = 0f
    private var navigationHeight = 54f
    private var fraction = 0f
    private var shown = false
    private var materialReady = false
    val waitingForFirstFrame get() = shown && (!root.isLaidOut || !materialReady)
    private var interactive = true
    private val root = object : FrameLayout(activity) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (!shown || !interactive) return false
            if (event.actionMasked == MotionEvent.ACTION_DOWN && GlassTouchRegions.regions(this).none { insideCapsule(it, event.rawX, event.rawY) }) return false
            return super.dispatchTouchEvent(event)
        }
    }.apply { clipChildren = false; clipToPadding = false }
    // The decor owns the overlay as a sibling of the activity content. The content root
    // survives feed and startup-container replacement during a cold-start fling.
    private val source = activity.findViewById<View>(android.R.id.content)
    private val scene = source?.let { NativeGpuBackdrop.create(it, compose, isolateCrop = true) }
    private fun dp(v: Float) = (v * activity.resources.displayMetrics.density).roundToInt()
    init {
        root.addView(compose, FrameLayout.LayoutParams(-1,-1))
        compose.setViewTreeLifecycleOwner(owner)
        compose.setViewTreeViewModelStoreOwner(owner)
        compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setParentCompositionContext(compose.createLifecycleAwareWindowRecomposer(lifecycle = owner.lifecycle))
        compose.setContent { Content() }
        root.visibility = View.INVISIBLE
        HookRuntime.log("[BiliCharm] HYPER_NAVIGATION_GPU="+(scene != null))
    }
    fun layout(inset: Int, extraLift: Float, height: Float = 54f) {
        if (safe==inset && lift==extraLift && navigationHeight==height && root.height>0) return
        safe=inset; lift=extraLift;navigationHeight=height
        val params = FrameLayout.LayoutParams(-1, NavigationHostMetrics.height(height, inset, extraLift,
            activity.resources.displayMetrics.density), Gravity.BOTTOM)
        if (root.parent == null) decor.addView(root, params) else root.layoutParams = params
        sync()
    }
    fun bind(items: List<SoftDockItem>, action: SoftDockItem?, dark: Boolean, config: Config) {
        SoftGlassRuntime.update(config)
        if (config.s("HOME_GLASS_ICON_STYLE") == "bilibili_default") {
            items.forEach(defaultIcons::prepare)
            action?.let(defaultIcons::prepare)
        }
        state=RenderState(items,action,dark,config)
    }
    fun collapse(value: Float) { fraction=value.coerceIn(0f,1f); sync() }
    fun visible(value: Boolean) { shown=value; sync() }
    fun interactive(value: Boolean) { interactive=value; sync() }
    fun sourceChanged() { scene?.requestSourceFrame() }
    private fun sync() {
        val visible=shown && fraction<.999f
        root.visibility=if(visible) View.VISIBLE else View.INVISIBLE
        root.alpha=HomeBarSync.opacity(fraction)
        root.translationY=(root.layoutParams.height+dp(4f))*fraction
        root.importantForAccessibility=if(visible && interactive) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        scene?.setActive(visible)
    }
    fun release() {
        defaultIcons.release()
        scene?.dispose(); GlassTouchRegions.clear(compose); compose.disposeComposition(); (root.parent as? ViewGroup)?.removeView(root); owner.dispose()
    }
    private fun insideCapsule(rect: Rect, x: Float, y: Float): Boolean {
        if(!rect.contains(x.toInt(),y.toInt())) return false
        val radius=minOf(rect.width(),rect.height())/2f
        val cx=x.coerceIn(rect.left+radius,rect.right-radius)
        val cy=y.coerceIn(rect.top+radius,rect.bottom-radius)
        return (x-cx)*(x-cx)+(y-cy)*(y-cy)<=radius*radius
    }
    private fun Modifier.captureRegion(key: String,startInset: Int=0,rtl: Boolean=false,maximumWidth: Int=Int.MAX_VALUE): Modifier = onGloballyPositioned { c ->
        val at=c.positionInRoot()
        val (left,right)=NavigationHostMetrics.touchInterval(c.size.width,startInset,maximumWidth,rtl)
        GlassTouchRegions.publishLocal(compose,key,Rect(at.x.roundToInt()+left,at.y.roundToInt(),
            at.x.roundToInt()+right,(at.y+c.size.height).roundToInt()))
    }
    // The bundled and downloaded drawings can have different optical bounds.
    // Adopt late artwork at the next real tab change, never mid-selection.
    @Composable private fun defaultPair(item: SoftDockItem) = remember(item.key, item.selected) {
        defaultIcons.snapshot(item.key, item.selected)
    }

    @Composable private fun Content() {
        val current=state
        if(current.items.isEmpty()) return
        val geometry=MiuixFloatingTabBarGeometry.resolve(NavigationBarGeometryTargets.HOME)
        val startInset=with(LocalDensity.current) { geometry.leftMarginDp.dp.roundToPx() }
        val maximumWidth=with(LocalDensity.current) {
            (geometry.maximumWidthDp?.dp ?: MiuixFloatingTabBarDefaults.maximumWidth(current.items.size,MiuixFloatingTabLayout.Stacked)).roundToPx()
        }
        val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
        val selected=current.items.firstOrNull { it.selected }?.key.orEmpty()
        val accent = Color(FloatingBarColors.selected(activity, current.config))
        val style=current.config.s("HOME_GLASS_ICON_STYLE")
        val items=current.items.map { item ->
            val painter=rememberVectorPainter(icon(item.key))
            val pair=when {
                item.key=="publish" -> null
                style=="bilibili_default" -> defaultPair(item)
                style=="bilibili" -> item.nativeSource?.let { nativeIcons.snapshot(it,item.nativeIcon,item.selected) }
                else -> null
            }
            val selected=pair?.selected?.let { remember(it) { BitmapPainter(it) } } ?: painter
            val unselected=pair?.unselected?.let { remember(it) { BitmapPainter(it) } } ?: painter
            MiuixFloatingTabItem(key=item.key,label=item.label,showLabel=current.config.s("HOME_GLASS_DISPLAY") != "icons",
                selectedIcon=selected,unselectedIcon=unselected,
                contentColor = if (item.selected) accent else Color.Unspecified,
                preserveOriginalIconColors = pair != null && style == "bilibili",
                iconScale=if(pair==null && item.key=="home") .95f else 1f,
                iconContent=if(pair!=null) { isSelected,tint -> BilibiliTabIcon(isSelected,selected,unselected,tint) } else null,
                badge=if(item.badge?.visibility==View.VISIBLE) "" else null,enabled=item.enabled)
        }
        HyperModifierNavigationHost(current.dark,current.config.b("HOME_FLOATING_GLASS_EFFECTS"),
            NavigationBarGeometryTargets.HOME,NavigationHostInsets(bottom=safe),scene,
            onDrawable = { materialReady = true }) { backdrop,bounds,height ->
            val action=current.action
            val choose:(MiuixFloatingTabItem)->Unit={ tab -> state.items.firstOrNull { it.key==tab.key }?.click?.invoke() }
            if(action==null) {
                MiuixFloatingTabBar(items,selected,choose,modifier=bounds.captureRegion("tabs",startInset,rtl,maximumWidth),
                    layout=MiuixFloatingTabLayout.Stacked,selectionVisible=items.any { it.key==selected },
                    backdrop=backdrop,height=height,geometryKey=NavigationBarGeometryTargets.HOME)
                GlassTouchRegions.remove(compose,"action")
            } else {
                val maxDockWidth=minOf(442.dp,minOf(MiuixFloatingTabBarDefaults.MaximumWidth,
                    MiuixFloatingTabBarDefaults.MaximumItemWidth*items.size)+MiuixFloatingTabBarDefaults.Height+24.dp)
                Row(bounds.widthIn(max=maxDockWidth).fillMaxWidth().height(height).padding(horizontal=8.dp),
                    horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    MiuixFloatingTabBar(items,selected,choose,modifier=Modifier.weight(1f).captureRegion("tabs",startInset,rtl,maximumWidth),
                        layout=MiuixFloatingTabLayout.Stacked,selectionVisible=items.any { it.key==selected },
                        backdrop=backdrop,height=height,geometryKey=NavigationBarGeometryTargets.HOME)
                    SoftGlassFloatingActionButton(onClick={ state.action?.click?.invoke() },
                        modifier=Modifier.captureRegion("action"),enabled=action.enabled,
                        containerColor=actionColor(current.config),contentColor=MiuixTheme.colorScheme.onPrimary,
                        size=height,backdrop=backdrop) {
                        val pair=when {
                            action.key=="publish" || action.key=="search" -> null
                            style=="bilibili_default" -> defaultPair(action)
                            style=="bilibili" -> action.nativeSource?.let { nativeIcons.snapshot(it,action.nativeIcon,action.selected) }
                            else -> null
                        }
                        if(pair!=null) BilibiliTabIcon(action.selected,
                            remember(pair.selected) { BitmapPainter(pair.selected) },
                            remember(pair.unselected) { BitmapPainter(pair.unselected) },
                            if (style == "bilibili") Color.Unspecified else LocalContentColor.current,
                            Modifier.size(MiuixFloatingTabBarDefaults.DetachedIconSize),action.label)
                        else Icon(icon(action.key),action.label,Modifier.size(
                            if(action.key=="publish") MiuixFloatingTabBarDefaults.TabIconSize else MiuixFloatingTabBarDefaults.DetachedIconSize))
                    }
                }
            }
        }
    }
    private fun actionColor(config: Config): Color = when(config.s("HOME_GLASS_ACTION_COLOR_MODE")) {
        "custom","theme","pink" -> Color(FloatingBarColors.actionBackground(activity,config) ?: 0xffff6698.toInt())
        else -> Color(0xffff6698)
    }
    private fun icon(key: String): ImageVector = when(key) {
        "dynamic","following" -> MiuixIcons.Messages
        "shop" -> MiuixIcons.Carrier
        "mine" -> MiuixIcons.ContactsCircle
        "search" -> MiuixIcons.Search
        "publish" -> FloatingPublishIcon
        else -> MiuixIcons.Home
    }
}
