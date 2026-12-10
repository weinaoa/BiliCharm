/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.AlertDialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.CompoundButton
import android.widget.ListAdapter
import android.widget.Switch
import android.widget.TextView
import android.widget.SeekBar
import android.widget.CheckedTextView
import androidx.core.util.size

/** Native framework dialogs otherwise inherit Material's teal accent from the host context. */
internal class CommentRuleStyle(private val accent: Int, private val muted: Int) {
    private fun alpha(color: Int, value: Int) = (color and 0x00ffffff) or (value shl 24)
    private val checked = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),
        intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(alpha(muted, 90), accent, muted))

    fun show(dialog: AlertDialog) {
        dialog.show()
        fun style(view: View) {
            when (view) {
                is CheckedTextView -> {
                    view.checkMarkTintList = checked
                    // Framework choice rows can put the indicator in drawableStart
                    // instead of checkMark (notably on newer Android versions).
                    view.compoundDrawableTintList = checked
                }
                is SeekBar -> {
                    view.progressTintList = ColorStateList.valueOf(accent)
                    view.thumbTintList = ColorStateList.valueOf(accent)
                }
                is Switch -> {
                    view.thumbTintList = checked
                    view.trackTintList = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),
                        intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(alpha(muted, 40), alpha(accent, 110), alpha(muted, 70)))
                }
                is CompoundButton -> view.buttonTintList = checked
                is EditText -> {
                    view.backgroundTintList = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),
                        intArrayOf(android.R.attr.state_focused), intArrayOf()),
                        intArrayOf(alpha(muted, 90), accent, muted))
                    view.highlightColor = alpha(accent, 75)
                    if (Build.VERSION.SDK_INT >= 29) {
                        view.textCursorDrawable?.mutate()?.setTint(accent)
                        view.textSelectHandle?.mutate()?.setTint(accent)
                        view.textSelectHandleLeft?.mutate()?.setTint(accent)
                        view.textSelectHandleRight?.mutate()?.setTint(accent)
                    }
                }
            }
            (view.background as? RippleDrawable)?.mutate()?.let { (it as RippleDrawable).setColor(ColorStateList.valueOf(alpha(accent, 35))) }
            if (view is ViewGroup) for (i in 0 until view.childCount) style(view.getChildAt(i))
        }
        // AlertDialog.show() runs before ListView creates its rows. Tint each
        // bound row, including rows created or recycled after scrolling.
        dialog.listView?.let { list ->
            val adapter = list.adapter ?: return@let
            val choices = list.checkedItemPositions?.clone()
            val selection = list.selectedItemPosition
            list.adapter = object : ListAdapter by adapter {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    adapter.getView(position, convertView, parent).also(::style)
            }
            if (choices != null) for (i in 0 until choices.size) {
                list.setItemChecked(choices.keyAt(i), choices.valueAt(i))
            }
            if (selection >= 0) list.setSelection(selection)
        }
        dialog.window?.decorView?.let(::style)
        for (id in listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)) {
            dialog.getButton(id)?.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(muted, accent)))
        }
    }
}
