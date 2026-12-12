/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.*
import android.os.SystemClock
import android.view.*
import android.view.accessibility.*
import java.util.ArrayList

/** Version-independent accessibility boundary; all business actions remain in the host. */
internal data class SoftDetailAction(val owner: View, val provider: AccessibilityNodeProvider?, val id: Int,
    val bounds: Rect, val label: String, val selected: Boolean, val enabled: Boolean,
    val nativeAction: String? = null, val selectedAccent: Int? = null, val click: (() -> Unit)? = null) {
    fun perform() {
        if (!enabled || !owner.isAttachedToWindow) return
        click?.let { it(); return }
        if (nativeAction?.let { NativeDetailSelectionHook.perform(owner,it) } == true) return
        if (provider?.performAction(id, AccessibilityNodeInfo.ACTION_CLICK, null) == true) return
        val at = IntArray(2); owner.getLocationOnScreen(at)
        val now = SystemClock.uptimeMillis()
        fun event(action: Int): MotionEvent {
            val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
            val point = MotionEvent.PointerCoords().apply { x = (bounds.centerX() - at[0]).toFloat(); y = (bounds.centerY() - at[1]).toFloat(); pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f; size = 1f }
            return MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, 1, arrayOf(pointer), arrayOf(point), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        }
        val down = event(MotionEvent.ACTION_DOWN)
        val accepted = try { owner.dispatchTouchEvent(down) } finally { down.recycle() }
        if (accepted) owner.postDelayed({
            if (owner.isAttachedToWindow) {
                val up = event(MotionEvent.ACTION_UP)
                try { owner.dispatchTouchEvent(up) } finally { up.recycle() }
            }
        }, 40)
    }
    companion object {
        fun matchesToolbar(actions: List<SoftDetailAction>, region: Rect): Boolean {
            if (actions.size !in 4..5) return false
            val ordered = actions.sortedBy { it.bounds.left }
            if (ordered.first().bounds.width() <= region.width() * .2f || ordered.take(3).any { it.provider == null }) return false
            val centers = ordered.map { it.bounds.centerY() }
            return centers.max() - centers.min() <= region.height() * .6f &&
                ordered.zipWithNext().all { (left, right) -> left.bounds.right <= right.bounds.left }
        }

        fun forView(view: View, target: View = view, label: String = ""): SoftDetailAction {
            val at = IntArray(2); target.getLocationOnScreen(at)
            return SoftDetailAction(view, null, -1, Rect(at[0], at[1], at[0]+target.width, at[1]+target.height), label, target.isSelected, target.isEnabled)
        }
        @androidx.annotation.RequiresApi(33)
        fun read(root: View, region: Rect? = null, selection: NativeActionSelection? = null): List<SoftDetailAction> {
            val out = ArrayList<SoftDetailAction>()
            val toolbars = mutableSetOf<List<SoftDetailAction>>()
            fun child(node: AccessibilityNodeInfo, i: Int) = ((Reflector.callMethod(node,"getChildId",i) as Number).toLong() shr 32).toInt()
            fun label(provider: AccessibilityNodeProvider, node: AccessibilityNodeInfo, depth: Int): String {
                if (depth > 8) return ""
                val own = node.text?.toString().orEmpty()
                if (own.isNotBlank()) return own
                return (0 until node.childCount).mapNotNull { provider.createAccessibilityNodeInfo(child(node,it)) }
                    .joinToString(" ") { label(provider,it,depth+1) }.trim().ifBlank { node.contentDescription?.toString().orEmpty() }
            }
            fun nodes(owner: View, provider: AccessibilityNodeProvider, id: Int, seen: MutableSet<Int>, depth: Int) {
                if (depth > 24 || seen.size > 160 || !seen.add(id)) return
                val node = provider.createAccessibilityNodeInfo(id) ?: return
                // We own a deliberately transparent native strip. Its provider's
                // visibility follows that alpha; it is still the action source.
                if (!node.isEnabled) return
                val area = Rect(); node.getBoundsInScreen(area)
                if (region != null && !area.isEmpty && !Rect.intersects(region, area)) return
                // Compose can enlarge a clickable target beyond the toolbar's measured row.
                val inToolbar = region == null || (region.contains(area.centerX(), area.centerY()) &&
                    area.height() <= region.height() * 1.25f)
                val minimumWidth = if (region == null) 20 else 0
                if (inToolbar && (node.isClickable || node.text != null && node.childCount == 0) &&
                    area.width() > minimumWidth && area.height() > 20) {
                    val text = label(provider,node,0)
                    val state = node.stateDescription?.toString().orEmpty()
                    out.add(SoftDetailAction(owner,if (node.isClickable) provider else null,id,area,text,
                        node.isSelected || node.isChecked || text.contains("取消点赞") || text.contains("取消收藏") ||
                            state in setOf("已选中","已点赞","已收藏","已赞"),node.isEnabled))
                    return
                }
                val subtreeStart = out.size
                for (i in 0 until node.childCount) nodes(owner,provider,child(node,i),seen,depth+1)
                if (region != null && inToolbar && area.width() >= region.width() * .65f) {
                    val subtree = out.subList(subtreeStart, out.size)
                    if (matchesToolbar(subtree, region)) toolbars += subtree.toList()
                }
            }
            fun visit(view: View) {
                val provider = view.accessibilityNodeProvider
                if (provider != null) {
                    try { nodes(view,provider,-1,HashSet(),0) } catch (_: Exception) {}
                } else if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
            visit(root)
            // Follow the retained-renderer contract: no forced host draw or GPU
            // readback on the UI thread, including when polling native actions.
            // The list can draw behind the toolbar. Prefer its own semantics subtree
            // over unrelated controls occupying the same screen coordinates.
            val actions = if (region == null) out else when (toolbars.size) {
                0 -> out.takeIf { matchesToolbar(it, region) }.orEmpty()
                1 -> toolbars.single()
                else -> emptyList()
            }
            val ordered=actions.sortedBy { it.bounds.left }
            return ordered.mapIndexed { index,action ->
                val native=selection ?: NativeDetailSelectionHook.states.get(action.owner)
                val selected=native?.resolve(index,ordered.size,action.selected) ?: action.selected
                val kind=when {
                    ordered.size in 4..5 && index==ordered.lastIndex -> "like"
                    ordered.size==5 && index==3 -> "favorite"
                    else -> null
                }
                action.copy(selected=selected,nativeAction=kind,selectedAccent=native?.accent)
            }
        }
    }
}
