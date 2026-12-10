/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object FloatingActionStyleTest {
    @JvmStatic fun main(args: Array<String>) {
        val base = Config()
        val mode = "HOME_GLASS_ACTION_COLOR_MODE"
        val color = "HOME_GLASS_ACTION_COLOR"
        check(FloatingActionStyle.background(base) { error("Default must not resolve a theme") } == null)
        check(!FloatingActionStyle.disabled(base, mode) && FloatingActionStyle.disabled(base, color))
        for (value in FloatingActionStyle.modes) {
            val configured = base.with(mode, value).with(color, "#12aBef")
            val closed = configured.with("HOME_GLASS_ACTION", "none")
            check(FloatingActionStyle.disabled(closed, mode) && FloatingActionStyle.disabled(closed, color))
            check(FloatingActionStyle.background(closed) { error("Closed action") } == null)
            check(FloatingActionStyle.disabled(configured, color) == (value != "custom"))
        }
        check(FloatingActionStyle.background(base.with(mode, "custom").with(color, "#12aBef")) { 0 } == 0xff12abef.toInt())
        check(FloatingActionStyle.background(base.with(mode, "theme")) { 0x123456 } == 0xff123456.toInt())
        check(FloatingActionStyle.background(base.with(mode, "pink")) { error("Pink is independent") } == 0xfffb7299.toInt())
        val available = BottomBarPolicy.available
        try {
            BottomBarPolicy.available = mutableListOf("home", "mine", "publish")
            val missingAction = base.with("HOME_GLASS_ACTION", "dynamic").with(mode, "custom")
            check(FloatingActionStyle.disabled(missingAction, mode) && FloatingActionStyle.disabled(missingAction, color))
        } finally { BottomBarPolicy.available = available }
        for ((key, invalid) in listOf(mode to "invalid", color to "#1234", color to "#80123456", color to "#GG1234")) {
            try { base.with(key, invalid); error("Accepted invalid background") }
            catch (expected: IllegalArgumentException) { }
        }
        val draft = SettingsDraft(base)
        draft.edit(mode, "custom")
        draft.edit(color, "#102030")
        check(draft.committed().s(mode) == "default")
        draft.edit("HOME_GLASS_ACTION", "none")
        draft.edit("HOME_GLASS_ACTION", "mine")
        check(draft.current().s(color) == "#102030")
        draft.saved()
        check(draft.committed().s(color) == "#102030")
        check(SettingsSearch.find("独立按钮背景颜色").any { it.field.key == mode })
        println("Floating action style: background modes, dependencies, validation and draft checks passed")
    }
}
