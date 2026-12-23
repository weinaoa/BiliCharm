// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.function.Supplier
import kotlin.math.roundToInt

internal object PlayerSpeedTipLayout {
    private val lockLabels = setOf("倍速中", "锁定倍速中")
    private val observed = WeakHashMap<View, Unit>()
    private val published = WeakHashMap<View, PositionSample>()

    fun install(dex: HostDex, enabled: Supplier<Boolean>) {
        val composeOwner = SpeedWidgets.composeTipOwner(dex)
        val count = SpeedWidgets.onViewCreated(SpeedWidgets.types(dex)) { owner, root ->
            val bubble = if (owner.name == composeOwner &&
                root.javaClass.name == "androidx.compose.ui.platform.ComposeView") root else {
                val label = SpeedWidgets.caption(root) { PlayerSpeedPolicy.isPlaybackTip(it) || it.toString() in lockLabels }
                    ?: return@onViewCreated
                SpeedWidgets.ancestors(label, root).firstOrNull { it === root || it.background != null }
                    ?: return@onViewCreated
            }
            if (observed.put(bubble, Unit) == null) NativePlacement(bubble, enabled).register(bubble)
        }
        HookRuntime.log("PLAYER_TIP_LAYOUT_READY factories=$count")
    }

    private data class Placement(val point: PlayerTipGeometry.Position, val frame: PlayerTipGeometry.Bounds,
                                 val player: PlayerTipGeometry.Bounds, val status: Int, val gap: Int,
                                 val holes: List<PlayerTipGeometry.Bounds>) {
        fun describe(width: Int, height: Int): String =
            "x=${point.left} y=${point.top} w=$width h=$height status=$status gap=$gap player=$player window=$frame holes=$holes"
    }

    private data class PositionSample(val kind: String, val placement: Placement, val width: Int, val height: Int)

    private fun bounds(view: View): PlayerTipGeometry.Bounds {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return PlayerTipGeometry.Bounds(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    private fun placement(anchor: View, width: Int, height: Int, story: Boolean = false): Placement? {
        val window = anchor.context.activityOwner()?.window
        val decor = window?.decorView ?: anchor.rootView
        val frame = bounds(decor)
        val player = bounds(anchor)
        val edges = ViewCompat.getRootWindowInsets(decor)
        // Story hides system bars during a hold. Keep its native 36dp top margin
        // below the stable status inset so the confirmation stays put on release.
        val stableTop = if (story) edges?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top else null
        val top = stableTop ?: decor.rootWindowInsets?.let { window?.visibleStatusTop(it) }
            ?: edges?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val holes = edges?.displayCutout?.boundingRects.orEmpty().map { cutout ->
            val x = frame.left + cutout.left
            val y = frame.top + cutout.top
            PlayerTipGeometry.Bounds(x, y, x + cutout.width(), y + cutout.height())
        }
        val gap = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
            if (story) 36f else BUBBLE_CLEARANCE_DP,
            anchor.resources.displayMetrics).roundToInt()
        val status = frame.top + top
        val point = PlayerTipGeometry.place(player, frame, status, holes, width, height, gap) ?: return null
        return Placement(point, frame, player, status, gap, holes)
    }

    fun layoutOverlay(anchor: ViewGroup, tip: TextView, story: Boolean) {
        val margin = 24 * anchor.resources.displayMetrics.density
        val widthLimit = maxOf(1, (anchor.width - margin).roundToInt())
        tip.measure(View.MeasureSpec.makeMeasureSpec(widthLimit, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.UNSPECIFIED)
        val resolved = placement(anchor, tip.measuredWidth, tip.measuredHeight, story) ?: return
        with(resolved) {
            val localLeft = point.left - player.left
            val localTop = point.top - player.top
            val width = tip.measuredWidth
            val height = tip.measuredHeight
            tip.layout(localLeft, localTop, localLeft + width, localTop + height)
            publish(tip, PositionSample("lock", this, width, height))
        }
    }

    private fun publish(view: View, candidate: PositionSample) {
        if (published[view] == candidate) return
        published[view] = candidate
        val description = candidate.placement.describe(candidate.width, candidate.height)
        DiagnosticLogs.record("PLAYER_TIP_POSITION", "kind=${candidate.kind} $description")
    }

    private class NativePlacement(view: View, private val enabled: Supplier<Boolean>) :
        View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private val target = WeakReference(view)
        private var tree: ViewTreeObserver? = null
        private var shiftX = 0f
        private var shiftY = 0f

        fun register(view: View) {
            view.addOnAttachStateChangeListener(this)
            if (view.isAttachedToWindow) onViewAttachedToWindow(view)
        }

        override fun onViewAttachedToWindow(view: View) {
            removeListener()
            tree = view.viewTreeObserver.also { it.addOnPreDrawListener(this) }
        }

        override fun onViewDetachedFromWindow(view: View) {
            removeListener()
            translateBy(view, -shiftX, -shiftY)
        }

        private fun removeListener() {
            tree?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            tree = null
        }

        // Track only the translation contributed by this listener. The host can animate the
        // same view between frames, and detaching must leave that animation's offset intact.
        private fun translateBy(view: View, x: Float, y: Float) {
            if (x != 0f) view.translationX += x
            if (y != 0f) view.translationY += y
            shiftX += x
            shiftY += y
        }

        override fun onPreDraw(): Boolean {
            val view = target.get() ?: return true
            val position = (view.parent as? View)?.takeIf { enabled.get() && view.isShown }
                ?.let { placement(it, view.width, view.height) }
            if (position == null) {
                translateBy(view, -shiftX, -shiftY)
            } else {
                val origin = bounds(view)
                translateBy(view, (position.point.left - origin.left).toFloat(), (position.point.top - origin.top).toFloat())
                publish(view, PositionSample("native", position, view.width, view.height))
            }
            return true
        }
    }

    private const val BUBBLE_CLEARANCE_DP = 10f
}
