/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object SettingsLocaleTest {
    @JvmStatic fun main(args: Array<String>) {
        check(SettingsText.sources().size > 650)
        val ui = Config.FIELDS.flatMap { listOfNotNull(it.label, it.help.takeIf(String::isNotEmpty)) } +
            SettingsPages.categories.flatMap { listOf(it.title, it.summary) } +
            SettingsPages.allPages().flatMap { page -> SettingsPages.groups(page).flatMap { spec ->
                listOf(spec.title) + spec.links.flatMap { listOf(it.title, it.summary) }
            } }
        for (source in ui + SettingsText.sources()) {
            check(SettingsText.text(source, "zh-CN") == source)
            val english = SettingsText.text(source, "en")
            if (source !in setOf("简体中文", "繁體中文"))
                check(english.none { it in '\u4e00'..'\u9fff' }) { "Missing English UI text: $source -> $english" }
            check(SettingsText.text(source, "zh-TW").isNotEmpty())
        }
        for (source in listOf(
            "在 LSPosed 或 NPatch 本地模式中启用 BiliCharm，勾选哔哩哔哩并重启客户端。",
            "框架： LSPosed · libxposed API 102\n弹幕接口： 已加载 · 手势接口： 未就绪",
            "首页", "关注", "我的", "主页底栏", "动态评论底栏", "视频评论底栏",
            "开启柔光玻璃材质后可调节", "官方哔哩哔哩 8.95.0。悬浮控件需要 Android 13 及以上。"
        )) check(SettingsText.text(source, "en").none { it in '一'..'鿿' }) { source }
        check(SettingsText.text("具体设置", "zh-TW") == "具體設定")
        check(SettingsText.text("界面语言", "en") == "Interface language")
        check(SettingsText.text("3.0 倍", "en") == "3.0x")
        check(SettingsText.option(PlayerSpeedPolicy.longPressLabel(null), "en") == "Bilibili default")
        check(SettingsText.option(PlayerSpeedPolicy.longPressLabel(null), "zh-TW") == "跟隨 B 站預設")
        check(SettingsText.text("2 条", "en") == "2 entries")
        check(SettingsText.option("关闭", "en") == "Off" && SettingsText.text("关闭", "en") == "Close")
        check(SettingsSearch.find("long-press speed", language = "en").any { it.field.key == "PLAYER_LONG_PRESS_SPEED_VALUE" })
        check(SettingsSearch.find("界面語言", language = "zh-TW").any { it.field.key == "APP_LANGUAGE" })
        check(SettingsSearch.find("floating main navigation", language = "en").any { it.field.key == "HOME_GLASS_BOTTOM_BAR" })
        check(SettingsSearch.find("播放器亮度與音量調整", language = "zh-TW").any { it.field.key == "LIVE_TABLET_LEVELS" })
        for (language in listOf("zh-CN", "zh-TW", "en")) check(Config().with("APP_LANGUAGE", language).s("APP_LANGUAGE") == language)
        check(runCatching { Config().with("APP_LANGUAGE", "xx") }.isFailure)
        check(SettingsSearch.find("scrolling streamer", language = "en").any { it.field.key == LiveNameFit.MARQUEE })
        check(SettingsSearch.find("跑馬燈", language = "zh-TW").any { it.field.key == LiveNameFit.MARQUEE })
        val raw = "评论区 /测试词/\n123456"
        val config = Config().with(CommentFilterOptions.TEXT, raw).with("APP_LANGUAGE", "en")
        check(config.s(CommentFilterOptions.TEXT) == raw) // UI language never rewrites stored rules.
        println("Offline languages: ${SettingsText.sources().size} UI strings, all schema labels/help, navigation, localized search and raw rule preservation passed")
    }
}
