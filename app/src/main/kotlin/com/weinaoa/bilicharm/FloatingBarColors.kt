/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import androidx.core.graphics.toColorInt

/**
 * One foreground palette for the home, dynamic and comment docks.
 */
class FloatingBarColors {
    constructor() {

    }

    companion object {
        @JvmStatic fun normal(dark: Boolean): Int {
            return (if (dark) Color.WHITE else Color.BLACK)
        }

        @JvmStatic fun selected(context: Context, config: Config): Int {
            return when (config.s("HOME_GLASS_COLOR_MODE")) {
                "custom" -> config.s("HOME_GLASS_COLOR").toColorInt()
                "theme" -> theme(context)
                else -> 0xfffb7299.toInt()
            }
        }

        @JvmStatic fun actionBackground(context: Context, config: Config): Int? {
            return FloatingActionStyle.background(config) { theme(context) }
        }

        @JvmStatic private fun theme(context: Context): Int {
            try {
                var id: Int = context.getResources().externalIdentifier("theme_color_tab_pink", "color", "tv.danmaku.bili")
                if ((id != 0)) {
                    return ((Reflector.callStaticMethod(Class.forName("com.bilibili.magicasakura.utils.ThemeUtils", false, context.getClassLoader()), "getColorById", context, id) as Number)).toInt()
                }
            } catch (ignored: Exception) {

            }
            var value: TypedValue = TypedValue()
            if (context.getTheme().resolveAttribute(android.R.attr.colorAccent, value, true)) {
                if (((value.type >= TypedValue.TYPE_FIRST_COLOR_INT) && (value.type <= TypedValue.TYPE_LAST_COLOR_INT))) {
                    return value.data
                }
                if ((value.resourceId != 0)) {
                    return context.getColor(value.resourceId)
                }
            }
            return 0xfffb7299.toInt()
        }
    }
}
