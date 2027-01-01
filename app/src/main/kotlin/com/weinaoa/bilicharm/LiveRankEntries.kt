// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.RelativeLayout
import android.widget.TextView

/** Both features can run independently. Measure them together before the rank row draws. */
internal class LiveRankEntries private constructor(private val content: ViewGroup) :
    ViewTreeObserver.OnPreDrawListener {
    private val observer = content.viewTreeObserver
    private var medal: TextView? = null
    private var sc: TextView? = null
    private var styled: LiveMedalRankRow? = null
    private var reported = false

    companion object {
        private val active = mutableMapOf<Activity, LiveRankEntries>()

        fun attach(activity: Activity, entry: TextView, medal: Boolean) {
            val row = active.getOrPut(activity) {
                LiveRankEntries(activity.findViewById(android.R.id.content)).also {
                    it.observer.addOnPreDrawListener(it)
                }
            }
            entry.gravity = Gravity.CENTER
            entry.setSingleLine()
            entry.includeFontPadding = false
            entry.visibility = View.GONE
            if (medal) row.medal = entry else row.sc = entry
            row.styled = null
            row.content.invalidate()
        }

        fun detach(activity: Activity, entry: TextView) {
            val row = active[activity] ?: return
            if (entry === row.sc) row.sc = null
            if (entry === row.medal) row.medal = null
            (entry.parent as? ViewGroup)?.removeView(entry)
            if (row.sc == null && row.medal == null) {
                // Before the first attach, ViewTreeObserver listeners migrate to the window.
                val observer = if (row.observer.isAlive) row.observer else row.content.viewTreeObserver
                observer.removeOnPreDrawListener(row)
                active.remove(activity)
            }
        }
    }

    private fun hide(): Boolean {
        medal?.visibility = View.GONE
        sc?.visibility = View.GONE
        return true
    }

    override fun onPreDraw(): Boolean = try {
        val target = LiveMedalRankRow.find(content)
        if (target == null || LiveMoreDrawerHook.visible(LiveMoreDrawerHook.find(content))) hide()
        else place(target)
    } catch (e: Throwable) {
        if (!reported) HookRuntime.log("LIVE_RANK_LAYOUT_UNSUPPORTED: ${e.javaClass.simpleName}")
        reported = true
        hide()
    }

    private fun place(target: LiveMedalRankRow): Boolean {
        val restyle = !target.sameStyle(styled)
        fun prepare(entry: TextView): Int {
            if (restyle) {
                entry.setTextSize(TypedValue.COMPLEX_UNIT_PX, target.paint.textSize)
                entry.setTextColor(target.paint.color)
                entry.typeface = target.paint.typeface
                entry.letterSpacing = target.paint.letterSpacing
                entry.setPadding(target.padding, 0, target.padding, 0)
                entry.background = GradientDrawable().apply {
                    setColor(target.color)
                    cornerRadius = target.radius
                }
            }
            if (entry.parent !== target.host) {
                (entry.parent as? ViewGroup)?.removeView(entry)
                target.host.addView(entry, RelativeLayout.LayoutParams(-2, target.height))
            } else if (entry.layoutParams.height != target.height) {
                entry.layoutParams = entry.layoutParams.apply { height = target.height }
            }
            entry.measure(View.MeasureSpec.makeMeasureSpec(target.row.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(target.height, View.MeasureSpec.EXACTLY))
            return entry.measuredWidth
        }
        val medalWidth = medal?.let(::prepare) ?: 0
        val scWidth = sc?.let(::prepare) ?: 0
        styled = target
        val slots = target.positions(medalWidth, scWidth) ?: return hide()
        var ready = true
        fun align(entry: TextView?, box: LiveMedalPlacement.Box?) {
            if (entry == null) return
            if (box == null) {
                entry.visibility = View.GONE
                return
            }
            entry.x = box.left.toFloat()
            entry.y = box.top.toFloat()
            entry.visibility = View.VISIBLE
            // A GONE child may keep its layout flag. Only wait for visible entries.
            if (entry.isLayoutRequested) ready = false
        }
        align(medal, slots.medal)
        align(sc, slots.sc)
        if (slots.medal != null) FeatureProbe.MEDAL.applied()
        if (!ready) target.host.requestLayout()
        return ready
    }
}
