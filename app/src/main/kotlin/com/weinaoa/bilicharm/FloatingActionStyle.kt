/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Independent action background choices and setting dependencies. */
internal object FloatingActionStyle {
    val modes = listOf("default", "theme", "pink", "custom")
    val labels = listOf("HyperModifier 默认", "跟随装扮", "Bilibili 粉 · #FB7299", "自定义颜色")

    fun disabled(config: Config, key: String): Boolean =
        config.s("HOME_GLASS_ACTION") == "none" || config.s("HOME_GLASS_ACTION") !in BottomBarPolicy.actionKeys() ||
            (key == "HOME_GLASS_ACTION_COLOR" && config.s("HOME_GLASS_ACTION_COLOR_MODE") != "custom")

    fun background(config: Config, theme: () -> Int): Int? {
        if (config.s("HOME_GLASS_ACTION") == "none") return null
        return when (config.s("HOME_GLASS_ACTION_COLOR_MODE")) {
            "theme" -> theme() or 0xff000000.toInt()
            "pink" -> 0xfffb7299.toInt()
            "custom" -> config.s("HOME_GLASS_ACTION_COLOR").substring(1).toInt(16) or 0xff000000.toInt()
            else -> null
        }
    }

}
