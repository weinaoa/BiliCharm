/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object FloatingActionStyleTest {
    @JvmStatic fun main(args: Array<String>) {
        val base = Config()
        val mode = "HOME_GLASS_COLOR_MODE"
        val color = "HOME_GLASS_COLOR"
        val oldMode = "HOME_GLASS_ACTION_COLOR_MODE"
        val oldColor = "HOME_GLASS_ACTION_COLOR"
        check(base.s(mode) == "pink" && base.s(color) == "#FB7299")
        check(oldMode !in base.values && oldColor !in base.values)
        check(SettingsSearch.choices(mode) == listOf("跟随装扮", "Bilibili 粉", "莫奈取色", "自定义颜色"))
        for (query in listOf("强调颜色", "独立按钮背景颜色", "选中颜色", "调色盘", "莫奈取色", "Monet", "消息角标", "红点")) {
            check(SettingsSearch.find(query).any { it.field.key == mode && it.page == "悬浮控件" }) { query }
        }
        check(SettingsText.option("莫奈取色", "en") == "Dynamic color (Monet)")
        val custom = FloatingAccent.custom(base, "#12aBef")
        check(custom.s(mode) == "custom" && custom.s(color) == "#12ABEF")
        for (value in FloatingAccent.options.keys) {
            val chosen = custom.with(mode, value).with("HOME_GLASS_ACTION", "none")
            val encoded = SettingsStore.encode(chosen)
            check(oldColor !in encoded)
            val read = SettingsStore.decode(encoded, base).config
            check(read.s(mode) == value && read.s(color) == "#12ABEF")
        }
        check(runCatching { base.with(mode, "default") }.isFailure)
        val draft = SettingsDraft(base)
        check(runCatching { draft.replace(FloatingAccent.custom(base, "#123")) }.isFailure && !draft.dirty())
        draft.replace(custom)
        check(draft.dirty() && draft.committed().s(mode) == "pink")
        draft.discard()
        check(draft.current().s(mode) == "pink" && draft.current().s(color) == "#FB7299")

        fun migrate(json: String): Config {
            val result = SettingsStore.decode(json, base)
            check(result.skipped.isEmpty())
            check(!result.config.b("HOME_GLASS_BOTTOM_BAR"))
            return result.config
        }
        check(migrate("""{"$mode":"monet","$oldMode":"default"}""").s(mode) == "monet")
        check(migrate("""{"$oldMode":"theme"}""").s(mode) == "theme")
        check(migrate("""{"$mode":"pink","$oldMode":"custom","$oldColor":"#123456"}""").s(color) == "#123456")
        check(migrate("""{"$oldMode":"custom","$oldColor":"#123456"}""").s(mode) == "custom")
        val conflict = migrate("""{"$mode":"custom","$color":"#123456","$oldMode":"custom","$oldColor":"#ABCDEF"}""")
        check(conflict.s(mode) == "custom" && conflict.s(color) == "#123456")
        check(FloatingAccent.fromPalette(false) { it } ==
            FloatingAccent(android.R.color.system_accent1_600, android.R.color.system_accent1_0))
        check(FloatingAccent.fromPalette(true) { it } ==
            FloatingAccent(android.R.color.system_accent1_200, android.R.color.system_accent1_800))
        check(FloatingAccent.fromRoles(false) { it } ==
            FloatingAccent(android.R.color.system_primary_light, android.R.color.system_on_primary_light))
        check(FloatingAccent.fromRoles(true) { it } ==
            FloatingAccent(android.R.color.system_primary_dark, android.R.color.system_on_primary_dark))
        check(HomeBadges.count("4") == "4" && HomeBadges.count("99+") == "99+")
        check(HomeBadges.count("活动").isEmpty() && HomeBadges.count("").isEmpty())
        println("Floating accent: four modes, one picker, legacy colors, drafts, Monet and badges passed")
    }
}
