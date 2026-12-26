/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView

/** Only the verified home toolbar/strip is tinted. The host still owns visibility, text and clicks. */
internal class HomeBadges(private val id: Int) {
    private val bound = mutableMapOf<View, Badge>()
    private var warned = false

    fun update(actions: List<View>, strip: View, accent: FloatingAccent) {
        if (id == 0) return
        bound.entries.removeAll { (view, binding) ->
            (!view.isShown || !view.isAttachedToWindow).also { if (it) binding.restore() }
        }
        for (action in actions) apply(action, accent)
        apply(strip, accent)
    }

    private fun apply(parent: View, accent: FloatingAccent) {
        val view = parent.findViewById<View>(id)?.takeIf { it.isShown } ?: return
        val badge = bound[view] ?: when {
            view is ImageView && view.layerType == View.LAYER_TYPE_NONE -> Dot(view)
            view is TextView && view.background != null -> Count(view)
            else -> {
                if (!warned) HookRuntime.log("HOME_BADGE_UNSUPPORTED: ${view.javaClass.name}")
                warned = true
                return
            }
        }.also { bound[view] = it }
        badge.tint(accent)
    }

    fun clear() {
        bound.values.forEach { it.restore() }
        bound.clear()
    }

    private interface Badge {
        fun tint(accent: FloatingAccent)
        fun restore()
    }

    // The host dot uses a custom drawable that can ignore Drawable.setTint.
    private class Dot(val view: ImageView) : Badge {
        private var applied: Int? = null
        override fun tint(accent: FloatingAccent) {
            if (applied == accent.primary && view.layerType == View.LAYER_TYPE_HARDWARE) return
            if (view.layerType == View.LAYER_TYPE_SOFTWARE) return
            view.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply {
                colorFilter = PorterDuffColorFilter(accent.primary, PorterDuff.Mode.SRC_IN)
            })
            applied = accent.primary
        }
        override fun restore() {
            if (view.layerType == View.LAYER_TYPE_HARDWARE) view.setLayerType(View.LAYER_TYPE_NONE, null)
        }
    }

    // NumberBadgeView draws with its own TextPaint. Tinting the whole layer would hide the digits.
    private class Count(val view: TextView) : Badge {
        private val fill = GradientDrawable().apply { cornerRadius = 1000f }
        private var original = view.background
        private var ink = view.paint.color
        private var applied: FloatingAccent? = null

        override fun tint(accent: FloatingAccent) {
            if (view.background !== fill) {
                original = view.background
                view.background = fill
            }
            if (applied != accent) fill.setColor(accent.primary)
            if (view.paint.color != applied?.onPrimary) ink = view.paint.color
            if (view.paint.color != accent.onPrimary) {
                view.paint.color = accent.onPrimary
                view.invalidate()
            }
            applied = accent
        }

        override fun restore() {
            if (view.background === fill) view.background = original
            if (view.paint.color == applied?.onPrimary) {
                view.paint.color = ink
                view.invalidate()
            }
        }
    }

    companion object {
        fun label(view: View?): String? {
            if (view == null || !view.isShown || view.alpha <= 0f) return null
            return if (view is TextView) count(view.text.toString()) else ""
        }

        // Match HyperModifier: null hides the badge, empty shows a dot.
        fun count(text: String): String = text.takeIf {
            it.length in 1..4 && it.removeSuffix("+").let { n -> n.isNotEmpty() && n.all(Char::isDigit) }
        }.orEmpty()
    }
}
