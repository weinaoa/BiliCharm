/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object SettingsSearchTest {
    @JvmStatic fun main(args: Array<String>) {
        check(!Config().b("STATUS_BAR_PROTECTION"))
        check(Config().with("STATUS_BAR_PROTECTION", true).b("STATUS_BAR_PROTECTION"))
        check(SettingsSearch.find("渐变保护").any { it.field.key == "STATUS_BAR_PROTECTION" })
        check(SettingsSearch.find("跳过窗口全屏").any { it.field.key == "LIVE_TABLET_DIRECT_FULLSCREEN" && it.page == "直播" })
        check(!Config().b("LIVE_TABLET_LEVELS"))
        val pinch = FeatureProbe.LIVE_PINCH
        val legacy = Config(mutableMapOf("FULLSCREEN_GESTURE" to true))
        check(!pinch.enabled(Config()) && !pinch.enabled(legacy))
        check(pinch.enabled(legacy.with(pinch.key, true)))
        check(!FeatureProbe.LIVE_GESTURE.enabled(Config().with(pinch.key, true)))
        for (query in listOf("双指缩放", "恢复屏幕", "还原屏幕"))
            check(SettingsSearch.find(query).any { it.field.key == pinch.key && it.page == "直播" })
        for (query in listOf("播放器亮度和音量调节", "手机竖屏", "平板亮度和音量手势"))
            check(SettingsSearch.find(query).any { it.field.key == "LIVE_TABLET_LEVELS" && it.page == "直播" })
        check(SettingsSearch.find("右侧音量").any { it.field.key == "LIVE_TABLET_LEVELS" && it.page == "直播" })
        check(Config.FIELDS.none { it.key == "LIVE_HIDE_CHAT_TOGGLE" })
        for (query in listOf("平板弹幕区箭头", "右侧箭头", "隐藏平板弹幕区开关", "LIVE_HIDE_CHAT_TOGGLE"))
            check(SettingsSearch.find(query).any { it.field.key == LiveComponent.ITEMS && it.page == "直播" })
        val entries = SettingsSearch.entries()
        val controls = SettingsPages.allPages().flatMap { page -> SettingsPages.groups(page).flatMap { it.keys } }
        check(entries.filterNot { it.navigation }.map { it.field.key }.toSet() == controls.toSet())
        check(entries.map { it.field.key }.distinct().size == entries.size)
        repeat(3) { Config() }
        check(SettingsSearch.entries().size == entries.size)
        check(SettingsSearch.find("  ").isEmpty())
        check(SettingsSearch.find("不存在的设置").isEmpty())
        check(SettingsSearch.find("沉浸导航栏").first().field.key == "NAVIGATION_EDGE_TO_EDGE")
        check(SettingsSearch.find("小白条").any { it.field.key == "NAVIGATION_EDGE_TO_EDGE" })
        check(SettingsSearch.find("navigation_edge_to_edge").single().field.key == "NAVIGATION_EDGE_TO_EDGE")
        for (key in listOf(TopBackground.KEY, "HOME_GLASS_DISPLAY")) {
            check(entries.single { it.field.key == key }.category == "外观 › 顶栏底栏")
        }
        for (key in listOf("HOME_FLOATING_GLASS_EFFECTS", SoftGlassParameters.KEY)) {
            check(SettingsSearch.entries().single { it.field.key == key }.category == "外观 › 悬浮控件")
        }
        val floatingColors = SettingsSearch.find(" 悬浮\t颜色 ")
        check(floatingColors.all { it.page == "悬浮控件" || it.page == SettingsPages.FLOATING_TABS })
        check(floatingColors.any { it.field.key == "HOME_GLASS_ACTION_COLOR" && it.page == SettingsPages.FLOATING_TABS })
        check(SettingsSearch.find("悬浮底栏图标").first().category == "外观 › 悬浮控件 › 主界面底栏高级设置")
        check(floatingColors.any { it.field.key == "HOME_GLASS_COLOR_MODE" && it.page == "悬浮控件" })
        check(SettingsSearch.find("选中颜色").first().field.key == "HOME_GLASS_COLOR_MODE")
        check(SettingsSearch.find("详情选中颜色").any { it.page == "悬浮控件" })
        check(SettingsSearch.find("直播 勋章").isNotEmpty())
        check(SettingsSearch.find("直播 颜色").isEmpty())
        check(SettingsSearch.find("弹幕", limit = 2).size == 2)
        check(SettingsSearch.find("弹幕", limit = 0).isEmpty())
        val index = SettingsSearch.Index(entries, "en")
        val languageLabel = SettingsText.text(entries.single { it.field.key == "APP_LANGUAGE" }.field.label, "en")
        check(index.find(languageLabel).first().field.key == "APP_LANGUAGE")
        check(index.find("ＧＬＡＳＳ") == index.find("glass"))
        check(index.find("ＧＬＡＳＳ").isNotEmpty())
        check(entries.single { it.field.key == "MAX_DIST" }.page == "弹幕合并设置")
        check(entries.single { it.field.key == "REPORT_DETAILS" }.page == "弹幕合并设置")
        check(entries.single { it.field.key == "REPORT_STATS" }.category == "优化 › 弹幕 › 弹幕合并设置")
        check(entries.single { it.field.key == "APP_THEME" }.let { it.page == "home" && it.category == "模块" })
        check(SettingsSearch.find("诊断").map { it.page }.toSet() == setOf("运行诊断", "功能检测"))
        check(SettingsSearch.find("日志").all { it.page == "运行诊断" })
        check(SettingsSearch.find("弹幕统计").any { it.page == "弹幕合并设置" })
        check(entries.single { it.field.key == "HOME_HIDE_BOTTOM_BAR" }.page == "顶栏底栏")
        for (key in listOf("HOME_GLASS_BOTTOM_BAR", "HOME_GLASS_TOP_BAR", "VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR")) {
            check(entries.single { it.field.key == key }.category == "外观 › 悬浮控件")
        }
        check(SettingsSearch.find("弹幕") == SettingsSearch.find("弹幕"))
        val regressions = mapOf(
            "导航栏沉浸" to "NAVIGATION_EDGE_TO_EDGE", "粉丝牌点亮" to "LIVE_MEDAL",
            "粉丝勋章" to "LIVE_MEDAL", "发布" to "HOME_GLASS_ACTION", "深色" to "APP_THEME",
            "夜间模式" to "APP_THEME", "自动隐藏底栏" to "HOME_HIDE_BOTTOM_BAR",
            "弹幕输入框" to "VIDEO_GLASS_TOP_BAR", "视频评论悬浮底栏" to "VIDEO_GLASS_BOTTOM_BAR", "毛玻璃" to "HOME_FLOATING_GLASS_EFFECTS",
            "直播全屏" to "FULLSCREEN_GESTURE", "禁用切房" to "LIVE_DISABLE_VERTICAL_SWIPE",
            "更多直播" to "LIVE_DISABLE_MORE_DRAWER", "禁止左滑" to "LIVE_DISABLE_MORE_DRAWER",
            "跟随装扮" to "HOME_GLASS_COLOR_MODE", "自定义长按倍速" to "PLAYER_LONG_PRESS_SPEED_VALUE",
            "导入" to "PAGE_配置备份", "版本号" to "PAGE_关于", "白名单" to "WHITELIST",
            "模糊背景" to "HOME_FLOATING_GLASS_EFFECTS", "拼音" to "TRIM_PINYIN")
        for ((query, key) in regressions) check(SettingsSearch.find(query).any { it.field.key == key }) { "Missing $query -> $key" }
        check(SettingsSearch.find("粉丝牌背景模糊").isEmpty())
        check(SettingsSearch.find("ｎａｖｉｇａｔｉｏｎ＿ｅｄｇｅ＿ｔｏ＿ｅｄｇｅ").single().field.key == "NAVIGATION_EDGE_TO_EDGE")
        check(SettingsSearch.find("开屏白屏").isEmpty())
        println("Settings search routing, keywords and feature / module boundaries verified")
    }
}
