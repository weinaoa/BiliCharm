/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.view.isNotEmpty

/** Shared native controls for the settings pages and parameter editor. */
internal class SettingsWidgets(val context: Context, val dark: Boolean, val language: String = "zh-CN") {
    val ink = if (dark) 0xfff7eef3.toInt() else 0xff30212b.toInt()
    val muted = if (dark) 0xffb8b8b8.toInt() else 0xff595959.toInt()
    val background = if (dark) 0xff141414.toInt() else 0xfff6f6f6.toInt()
    val surface = if (dark) 0xff222222.toInt() else 0xffffffff.toInt()
    val accent = if (dark) 0xfff6afcb.toInt() else 0xff963957.toInt()
    val rule = if (dark) 0xff393939.toInt() else 0xffe6e6e6.toInt()
    val ripple = ColorStateList.valueOf((accent and 0x00ffffff) or 0x20000000)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density + .5f).toInt()
    fun label(value: String, size: Int = 15, color: Int = ink) = TextView(context).apply {
        text = SettingsText.text(value, language); textSize = size.toFloat(); setTextColor(color); includeFontPadding = false
    }
    fun row() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(60)
        setPaddingRelative(dp(18), dp(14), dp(18), dp(14))
    }

    fun toolbar() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(12), dp(4), dp(8), dp(4))
        minimumHeight = dp(60)
        setBackgroundColor(surface)
    }

    fun card() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(10).toFloat() }
        clipToOutline = true
    }

    fun addCardRow(card: LinearLayout, row: View) {
        if (card.isNotEmpty()) card.addView(divider(), LinearLayout.LayoutParams(-1, dp(1)).apply {
            marginStart = dp(18)
            marginEnd = dp(18)
        })
        card.addView(row)
    }

    fun divider() = View(context).apply { setBackgroundColor(rule) }

    class SliderRow(val view: LinearLayout, val bar: SeekBar, val amount: TextView)

    fun sliderRow(title: String, limit: Int, hint: String? = null, change: SliderRow.(Int) -> Unit): SliderRow {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(16), dp(12), dp(16), dp(4))
        }
        val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        line.addView(label(title), LinearLayout.LayoutParams(0, -2, 1f))
        val amount = label("", 13, accent)
        line.addView(amount)
        box.addView(line)
        if (hint != null) box.addView(label(hint, 13, muted).apply { setPadding(0, dp(4), 0, 0) })
        val bar = SeekBar(context).apply {
            contentDescription = SettingsText.text(title, language)
            max = limit
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = progressTintList
            progressBackgroundTintList = ColorStateList.valueOf(rule)
            (background as? android.graphics.drawable.RippleDrawable)?.setColor(ripple)
            minimumHeight = dp(48)
        }
        val row = SliderRow(box, bar, amount)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) row.change(progress)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        box.addView(bar, LinearLayout.LayoutParams(-1, dp(48)))
        return row
    }

    fun switch(label: String, checked: Boolean) = Switch(context).apply {
        contentDescription = SettingsText.text(label, language); isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(if (dark) 0xfff5aec7.toInt() else 0xffba3c67.toInt(), if (dark) 0xffb8b8bd.toInt() else 0xfffafafa.toInt()))
        trackTintList = ColorStateList(states, intArrayOf(if (dark) 0xff805266.toInt() else 0xffe8afc3.toInt(), if (dark) 0xff5c5c62.toInt() else 0xffc4c4cc.toInt()))
    }
    fun action(title: String, action: () -> Unit) = label(title, 15, accent).apply {
        gravity = Gravity.CENTER; minHeight = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        setTypeface(typeface, Typeface.BOLD)
        setOnClickListener { action() }
    }
}
