// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.annotation.SuppressLint
import android.content.SharedPreferences

/** Configuration callers use the disk-write result before acknowledging a save. */
@SuppressLint("UseKtx")
internal inline fun SharedPreferences.editAndCommit(change: SharedPreferences.Editor.() -> Unit): Boolean {
    val editor = edit()
    editor.change()
    return editor.commit()
}
