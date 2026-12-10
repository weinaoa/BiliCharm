// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Insets
import android.os.Build
import android.view.WindowInsets

internal enum class NativeInsetProjection {
    Status, Navigation;

    fun omitFromContent(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT < 30) {
            val top = if (this == Status) 0 else insets.systemWindowInsetTop
            val bottom = if (this == Navigation) 0 else insets.systemWindowInsetBottom
            return insets.replaceSystemWindowInsets(insets.systemWindowInsetLeft, top, insets.systemWindowInsetRight, bottom)
        }

        val source = when (this) {
            Status -> WindowInsets.Type.statusBars()
            Navigation -> WindowInsets.Type.navigationBars()
        }
        val content = WindowInsets.Builder(insets)
        content.setInsetsIgnoringVisibility(source, Insets.NONE)
        content.setInsets(source, Insets.NONE)
        if (this == Status) content.setDisplayCutout(null)
        return content.build()
    }
}
