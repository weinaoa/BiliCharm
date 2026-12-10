/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface

/** Localizes module-owned dialog chrome; EditText and document contents stay untouched. */
internal class SettingsDialogBuilder(context: Context, private val language: String) : AlertDialog.Builder(context) {
    private fun text(value: CharSequence?) = value?.let { SettingsText.text(it.toString(), language) }
    override fun setTitle(title: CharSequence?): SettingsDialogBuilder = apply { super.setTitle(text(title)) }
    override fun setMessage(message: CharSequence?): SettingsDialogBuilder = apply { super.setMessage(text(message)) }
    override fun setPositiveButton(label: CharSequence?, listener: DialogInterface.OnClickListener?): SettingsDialogBuilder =
        apply { super.setPositiveButton(text(label), listener) }
    override fun setNegativeButton(label: CharSequence?, listener: DialogInterface.OnClickListener?): SettingsDialogBuilder =
        apply { super.setNegativeButton(text(label), listener) }
    override fun setNeutralButton(label: CharSequence?, listener: DialogInterface.OnClickListener?): SettingsDialogBuilder =
        apply { super.setNeutralButton(text(label), listener) }
    override fun setItems(items: Array<out CharSequence>?, listener: DialogInterface.OnClickListener?): SettingsDialogBuilder =
        apply { super.setItems(items?.map { SettingsText.text(it.toString(), language) }?.toTypedArray(), listener) }
    override fun setSingleChoiceItems(items: Array<out CharSequence>?, checked: Int, listener: DialogInterface.OnClickListener?): SettingsDialogBuilder =
        apply { super.setSingleChoiceItems(items?.map { SettingsText.option(it.toString(), language) }?.toTypedArray(), checked, listener) }
}
