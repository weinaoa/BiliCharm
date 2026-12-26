/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import androidx.annotation.RequiresApi
import androidx.core.graphics.toColorInt

/** Read only Material 3 primary/onPrimary, without theming the host Activity. */
internal data class FloatingAccent(val primary: Int, val onPrimary: Int) {
    companion object {
        val options = mapOf("theme" to "跟随装扮", "pink" to "Bilibili 粉", "monet" to "莫奈取色", "custom" to "自定义颜色")
        val pink = FloatingAccent(0xfffb7299.toInt(), Color.WHITE)

        fun custom(config: Config, hex: String) = Config(config.values + mapOf(
            "HOME_GLASS_COLOR_MODE" to "custom", "HOME_GLASS_COLOR" to hex.uppercase(java.util.Locale.ROOT)))

        fun solid(color: Int): FloatingAccent {
            val opaque = color or Color.BLACK
            return FloatingAccent(opaque, if (Color.luminance(opaque) > .5f) Color.BLACK else Color.WHITE)
        }

        fun monet(context: Context, dark: Boolean): FloatingAccent? = try {
            when {
                Build.VERSION.SDK_INT >= 34 -> fromRoles(dark, context::getColor)
                Build.VERSION.SDK_INT >= 31 -> fromPalette(dark, context::getColor)
                else -> null
            }
        } catch (_: Resources.NotFoundException) {
            null
        }

        // Match AndroidX DynamicTonalPalette without building a full scheme on every dock refresh.
        @RequiresApi(34)
        inline fun fromRoles(dark: Boolean, color: (Int) -> Int) = if (dark) {
            FloatingAccent(color(android.R.color.system_primary_dark), color(android.R.color.system_on_primary_dark))
        } else {
            FloatingAccent(color(android.R.color.system_primary_light), color(android.R.color.system_on_primary_light))
        }

        @RequiresApi(31)
        inline fun fromPalette(dark: Boolean, color: (Int) -> Int) = if (dark) {
            FloatingAccent(color(android.R.color.system_accent1_200), color(android.R.color.system_accent1_800))
        } else {
            FloatingAccent(color(android.R.color.system_accent1_600), color(android.R.color.system_accent1_0))
        }
    }
}

/** One foreground palette for the home, dynamic and comment docks. */
class FloatingBarColors {
    companion object {
        @JvmStatic fun normal(dark: Boolean): Int {
            return (if (dark) Color.WHITE else Color.BLACK)
        }

        fun selected(context: Context, config: Config, dark: Boolean): Int = accent(context, config, dark).primary

        internal fun accent(context: Context, config: Config, dark: Boolean): FloatingAccent =
            when (config.s("HOME_GLASS_COLOR_MODE")) {
                "custom" -> FloatingAccent.solid(config.s("HOME_GLASS_COLOR").toColorInt())
                "theme" -> FloatingAccent.solid(theme(context))
                "monet" -> FloatingAccent.monet(context, dark) ?: FloatingAccent.pink
                else -> FloatingAccent.pink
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
