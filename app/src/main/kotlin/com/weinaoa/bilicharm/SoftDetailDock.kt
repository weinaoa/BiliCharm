/* SPDX-License-Identifier: GPL-3.0-only
 * Host actions and native view ownership only; the complete navigation renderer is HyperModifier.
 */
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.*
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.*
import com.weinaoa.bilicharm.hypermodifier.ui.base.feedback.miuixControlFeedback
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassSurface
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassIconButton
import com.kyant.shapes.Capsule
import kotlin.math.roundToInt

@androidx.annotation.RequiresApi(33)
internal class SoftDetailDock(private val activity: Activity,private var source: View,
    private val destination: FrameLayout,private val dynamic: Boolean,
    private val targetKey: String=if(dynamic) NavigationBarGeometryTargets.DYNAMIC else NavigationBarGeometryTargets.VIDEO,
    private val composeActions: (() -> List<SoftDetailAction>)? = null,
    private val page: String=if(dynamic) "动态" else "视频",
    private val verifyClick: (() -> Boolean)? = null) {
    val panel=FrameLayout(activity).apply { clipChildren=false;clipToPadding=false }
    val surface=View(activity).apply { alpha=0f;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val compose=ComposeView(injectedComposeContext(activity))
    private val owner=InjectedViewTreeOwner()
    private val decor = source.rootView
    private class NativeState(view: View) {
        val alpha = view.alpha
        val accessibility = view.importantForAccessibility
        fun restore(view: View) {
            if (view.alpha == 0f) view.alpha = alpha
            view.importantForAccessibility = accessibility
        }
    }
    private val hidden = java.util.IdentityHashMap<View, NativeState>()
    private var scene by mutableStateOf<NativeGpuBackdrop?>(null)
    private var insets by mutableStateOf(NavigationHostInsets())
    private var backdropSource: View?=null
    private var sampling=true
    private val backdropLayout=ViewTreeObserver.OnGlobalLayoutListener { updateBackdrop() }
    private val snapshots=NativeTabIconSnapshotter(activity.resources,activity.theme,includeMonochrome=false)
    private val icons=mutableMapOf<String,ImageView>()
    private val glyphs=mutableMapOf<Int,Drawable?>()
    private var entries by mutableStateOf(emptyList<SoftDetailAction>())
    private var dark by mutableStateOf(false)
    private var effects by mutableStateOf(true)
    private var selectedColor by mutableIntStateOf(0xfffb7299.toInt())
    private var useNativeAccent by mutableStateOf(false)
    private var checked=0L
    private var released=false
    init {
        updateBackdrop()
        decor.viewTreeObserver.addOnGlobalLayoutListener(backdropLayout)
        panel.addView(surface,FrameLayout.LayoutParams(-1,0,Gravity.BOTTOM))
        panel.addView(compose,FrameLayout.LayoutParams(-1,-1))
        destination.addView(panel,FrameLayout.LayoutParams(-1,-1))
        compose.setViewTreeLifecycleOwner(owner);compose.setViewTreeViewModelStoreOwner(owner);compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setParentCompositionContext(compose.createLifecycleAwareWindowRecomposer(lifecycle=owner.lifecycle))
        compose.setContent { Content() }
        refresh(true)
        if (composeActions == null) hideSource()
        scene?.setActive(true)
    }

    private fun hideSource() {
        hidden.getOrPut(source) { NativeState(source) }
        source.alpha = 0f
        source.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    // Video pages keep both inputs attached during the page animation. Keep the outgoing
    // one hidden too, without replacing the ComposeView or the retained backdrop.
    fun bindCommentInput(next: ViewGroup) {
        check(!released && !dynamic && composeActions == null && next.rootView === decor)
        hidden.entries.removeIf { (view, state) ->
            val detached = !view.isAttachedToWindow || view.rootView !== decor
            if (detached) state.restore(view)
            detached
        }
        source = next
        hideSource()
        updateBackdrop()
        refresh(true)
    }
    fun layout(left: Int,right: Int,bottom: Int,parameters: SoftGlassParameters) {
        insets=NavigationHostInsets(left,right,bottom)
        val density=activity.resources.displayMetrics.density
        val height=(parameters.geometryFor(targetKey).heightDp.takeIf { it>0f } ?: 54f)*density
        val margin=NavigationHostMetrics.bottom(bottom,parameters.lift,density)
        val current=surface.layoutParams as FrameLayout.LayoutParams
        if(current.height!=height.roundToInt() || current.bottomMargin!=margin) {
            surface.layoutParams=FrameLayout.LayoutParams(-1,height.roundToInt(),Gravity.BOTTOM).apply { bottomMargin=margin }
        }
    }
    fun appearance(isDark: Boolean,enabled: Boolean,tint: Int=selectedColor,nativeAccent: Boolean=false) {
        dark=isDark;effects=enabled;selectedColor=tint;useNativeAccent=nativeAccent;refresh()
    }
    fun sampling(active: Boolean) { sampling=active;scene?.setActive(active && effects && !released) }
    private fun updateBackdrop() {
        if(released) return
        val next=DetailBackdropSource.find(source,decor)
        if(next===backdropSource) return
        scene?.dispose();backdropSource=next;scene=next?.let { NativeGpuBackdrop.create(it,compose) }
        scene?.setActive(sampling && effects)
        val name=next?.let { runCatching { it.resources.getResourceEntryName(it.id) }.getOrDefault(it.javaClass.simpleName) } ?: "unavailable"
        DiagnosticLogs.record("PLAYER_GLASS_SOURCE","page=$page root=$name retained=${scene!=null} surfaceFree=true")
    }
    fun refresh(force: Boolean=false) {
        if(released || !force && SystemClock.uptimeMillis()-checked<400) return
        checked=SystemClock.uptimeMillis()
        entries=composeActions?.invoke() ?: if(dynamic) SoftDetailAction.read(source) else {
            val input=find("input");val emotion=find("emotion")
            if(input==null || emotion==null) emptyList()
            else listOf(SoftDetailAction.forView(source,input,"写评论"),SoftDetailAction.forView(source,emotion,"表情"))
        }
    }
    private fun find(name: String): View? {
        val id=activity.resources.externalIdentifier(name,"id",activity.packageName)
        return if(id==0) null else source.findViewById(id)
    }
    private fun kind(index: Int): String=when {
        index==0 -> "写评论"
        !dynamic -> "表情"
        index==1 -> "转发"
        index==2 -> "评论"
        index==entries.lastIndex -> "点赞"
        else -> "收藏"
    }
    private fun glyph(kind: String,selected: Boolean): ImageView? {
        if(!dynamic) return find("emotion") as? ImageView
        val name=when(kind) {
            "转发" -> "dy_ic_arrow_share_line_24"
            "评论" -> "dy_ic_bubble_comment_line_24"
            "点赞" -> if(selected) "dy_ic_hand_thumbsup_fill_24" else "dy_ic_hand_thumbsup_line_24"
            else -> if(selected) "dy_ic_star_favorite_fill_24" else "dy_ic_star_favorite_line_24"
        }
        val id=activity.resources.externalIdentifier(name,"drawable",activity.packageName)
        if(id==0) return null
        return icons.getOrPut(kind) { ImageView(activity) }.apply {
            setImageDrawable(glyphs.getOrPut(id) { activity.getDrawable(id) })
        }
    }
    private fun Modifier.region(key: String): Modifier=onGloballyPositioned { coordinates ->
        val at=coordinates.positionInRoot()
        GlassTouchRegions.publishLocal(compose,key,Rect(at.x.roundToInt(),at.y.roundToInt(),
            (at.x+coordinates.size.width).roundToInt(),(at.y+coordinates.size.height).roundToInt()))
    }
    @Composable private fun Content() {
        if(entries.size<2) return
        val geometry=MiuixFloatingTabBarGeometry.resolve(targetKey)
        val items=entries.drop(1).mapIndexed { offset,entry ->
            val index=offset+1
            val kind=kind(index)
            val native=glyph(kind,entry.selected)
            val pair=native?.let { snapshots.snapshot(it,it,entry.selected) }
            val painter=pair?.let {
                remember(it.selected,it.unselected,entry.selected) { BitmapPainter(if(entry.selected) it.selected else it.unselected) }
            } ?: remember { ColorPainter(Color.Transparent) }
            val actionColor = if (entry.selected) {
                Color(if (useNativeAccent) entry.selectedAccent ?: selectedColor else selectedColor)
            } else Color.Unspecified
            MiuixFloatingTabItem(key=index.toString(),label=entry.label.ifBlank { kind },
                selectedIcon=painter,unselectedIcon=painter,enabled=entry.enabled,
                contentColor=actionColor, actionButton=true,
                iconContent={ _,tint ->
                    Icon(painter,null,Modifier.fillMaxSize().semantics {
                        contentDescription="$page"+"底栏："+kind
                        if(kind=="点赞" || kind=="收藏") stateDescription=if(entry.selected) "已选中" else "未选中"
                    },tint=tint)
                })
        }
        HyperModifierNavigationHost(dark,effects,targetKey,insets,scene) { backdrop,bounds,height ->
            // Geometry belongs to the complete two-capsule toolbar. Each surface
            // then uses the same upstream material/runtime without a second inset.
            Box(bounds.padding(start=geometry.leftMarginDp.dp)
                .widthIn(max=geometry.maximumWidthDp?.dp ?: MiuixFloatingTabBarDefaults.MaximumWidth)
                .fillMaxWidth().height(height)) {
                val gap=8.dp
                Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(gap),verticalAlignment=Alignment.CenterVertically) {
                    val feedback=remember { MutableInteractionSource() }
                    Box(Modifier.weight(1f).fillMaxHeight().region("input")
                        .floatingNavigationShadow(Capsule(),dark)
                        .miuixControlFeedback(enabled=entries.first().enabled,shape=Capsule())) {
                        SoftGlassSurface(Modifier.fillMaxSize(),backdrop=backdrop) {
                            val inputSource=if(dynamic || composeActions != null) null else find("input") as? TextView
                            val label=if(dynamic) "写评论" else if (composeActions != null) entries.first().label.ifBlank { "写评论" } else inputSource?.text?.takeIf { it.isNotBlank() }?.toString()
                                ?: inputSource?.hint?.toString() ?: "说点什么吧"
                            Box(Modifier.fillMaxSize().clickable(interactionSource=feedback,indication=null,
                                enabled=entries.first().enabled,role=Role.Button,onClick={invoke(0)})
                                .semantics { contentDescription="$page"+"底栏：写评论" }
                                .padding(horizontal=16.dp),contentAlignment=Alignment.CenterStart) {
                                Text(label,color=Color(FloatingBarColors.normal(dark)),style=MaterialTheme.typography.bodyLarge,
                                    maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if(dynamic) {
                        MiuixFloatingTabBar(items=items,selectedKey="",onItemSelected={invoke(it.key.toInt())},
                            modifier=Modifier.weight(1f).region("actions"),layout=MiuixFloatingTabLayout.Stacked,
                            fillAvailableWidth=true,selectionVisible=false,backdrop=backdrop,height=height,
                            geometryOverride=FloatingNavigationGeometryOverride(heightDp=height.value))
                    } else {
                        SoftGlassIconButton(onClick={invoke(1)},enabled=entries[1].enabled,
                            modifier=Modifier.region("actions").semantics { contentDescription="$page"+"底栏：表情" },
                            size=height,backdrop=backdrop) {
                            if (composeActions != null) {
                                val ink = Color(FloatingBarColors.normal(dark))
                                androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx())
                                    drawCircle(ink, size.width * .44f, style = stroke)
                                    for (x in listOf(.35f, .65f)) drawCircle(ink, size.width * .05f,
                                        androidx.compose.ui.geometry.Offset(size.width*x, size.height*.4f))
                                    drawArc(ink, 25f, 130f, false, center * .55f, size * .45f, style = stroke)
                                }
                            } else {
                                val painter = checkNotNull(items.first().unselectedIcon)
                                Icon(painter,null,Modifier.size(MiuixFloatingTabBarDefaults.DetachedIconSize),
                                    tint=Color(FloatingBarColors.normal(dark)))
                            }
                        }
                    }
                }
            }
        }
    }
    private fun invoke(index: Int) {
        if(released) return
        val expected = entries.getOrNull(index) ?: return
        if (verifyClick?.invoke() == false) return
        refresh(true)
        val current = entries.getOrNull(index) ?: return
        if (current.nativeAction != expected.nativeAction) return
        current.perform()
        for(delay in longArrayOf(80,300,700)) panel.postDelayed({if(!released) refresh(true)},delay)
    }
    fun release() {
        if(released) return
        released=true
        decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(backdropLayout)
        scene?.dispose();scene=null;backdropSource=null;GlassTouchRegions.clear(compose)
        compose.disposeComposition();owner.dispose();destination.removeView(panel)
        hidden.forEach { (view, state) -> state.restore(view) }
        hidden.clear()
    }
}
