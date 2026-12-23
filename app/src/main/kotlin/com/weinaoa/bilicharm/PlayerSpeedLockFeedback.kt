/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.ref.WeakReference

internal open class PlayerSpeedLockFeedback {
    val state = PlayerSpeedLockState()
    var root = WeakReference<ViewGroup>(null)
    var downTime = 0L
        private set
    protected var pointerId = -1
        private set

    fun trackPress(event: MotionEvent) {
        downTime = event.downTime
        pointerId = event.getPointerId(0)
    }

    // Android can split a window gesture between the player and the comments.
    // Check after dispatch so a normal player UP gets to commit the drag first.
    fun endedAtWindow(event: MotionEvent): Boolean =
        event.downTime == downTime && endsPlayerPress(event.actionMasked, pointerId, event.getPointerId(event.actionIndex))

    protected open val story = false

    protected open fun onTipDetached() { state.finish(false) }

    fun finish(success: Boolean) {
        when (state.finish(success)) {
            PlayerSpeedLockState.Action.LOCK -> show("已经锁定 ${PlayerSpeedPolicy.label(state.speed)} 倍速", true)
            PlayerSpeedLockState.Action.UNLOCK -> show("已经恢复 1.0 倍速", true)
            PlayerSpeedLockState.Action.NONE -> hide()
        }
    }

    private var label: TextView? = null
    private val dismiss = Runnable { hide() }
    private val positionListener = android.view.ViewTreeObserver.OnPreDrawListener {
        root.get()?.let { parent -> label?.let { PlayerSpeedTipLayout.layoutOverlay(parent, it, story) } }
        true
    }
    private val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}
        override fun onViewDetachedFromWindow(v: View) { hide(); onTipDetached() }
    }

    fun show(text: String, briefly: Boolean = false) {
        val view = root.get() ?: return
        if (!view.isAttachedToWindow) return
        main.removeCallbacks(dismiss)
        val density = view.resources.displayMetrics.density
        val tip = label ?: TextView(view.context).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((16*density).toInt(), (8*density).toInt(), (16*density).toInt(), (8*density).toInt())
            // Match the native temporary-speed toast rather than introducing
            // a pill. Use its actual drawable as soon as the widget exists.
            background = nativeTipBackground?.newDrawable(resources)?.mutate() ?:
                GradientDrawable().apply { setColor(0xd9232323.toInt()); cornerRadius = 4*density }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            label = this
            view.overlay.add(this)
            view.addOnAttachStateChangeListener(detach)
            view.viewTreeObserver.addOnPreDrawListener(positionListener)
        }
        if (tip.text.toString() != text) {
            tip.text = text
            DiagnosticLogs.record("PLAYER_LOCK_TIP", text)
        }
        PlayerSpeedTipLayout.layoutOverlay(view, tip, story)
        if (briefly) main.postDelayed(dismiss, 1600)
    }

    fun applyNativeBackground() {
        label?.let { it.background = nativeTipBackground?.newDrawable(it.resources)?.mutate() }
    }

    fun hide() {
        main.removeCallbacks(dismiss)
        label?.let { root.get()?.overlay?.remove(it) }
        root.get()?.removeOnAttachStateChangeListener(detach)
        root.get()?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(positionListener)
        label = null
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        var nativeTipBackground: Drawable.ConstantState? = null
    }
}
