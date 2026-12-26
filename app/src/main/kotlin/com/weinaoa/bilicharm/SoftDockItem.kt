/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView

/** Host state and routing only; graphics belong to the imported navigation. */
internal data class SoftDockItem(val key: String,val label: String,val glyph: Drawable?,
    val badge: String?=null,val enabled: Boolean=true,val selected: Boolean=false,
    val nativeSource: View?=null,val nativeIcon: ImageView?=null,
    val defaultIconUrls: BilibiliDefaultIconUrls?=null,val click: ()->Unit)
