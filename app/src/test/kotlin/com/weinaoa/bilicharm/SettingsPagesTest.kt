/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object SettingsPagesTest {
    @JvmStatic fun main(args: Array<String>) {
        check(SettingsPageBottomInsets.resolve(edge = true, navigation = 24, keyboard = 0) == SettingsPageBottomInsets(0, 24))
        check(SettingsPageBottomInsets.resolve(edge = false, navigation = 24, keyboard = 0) == SettingsPageBottomInsets(24, 0))
        for (edge in listOf(false, true)) {
            check(SettingsPageBottomInsets.resolve(edge, navigation = 24, keyboard = 300) == SettingsPageBottomInsets(300, 0))
            check(SettingsPageBottomInsets.resolve(edge, navigation = 0, keyboard = 0) == SettingsPageBottomInsets(0, 0))
        }
        val pages = SettingsPages.allPages()
        check(pages.distinct() == pages)
        check(SettingsPages.categories.map { it.group }.distinct() == listOf("外观", "系统", "优化", "模块"))
        check(SettingsPages.categories.filter { it.group == "外观" }.map { it.title } == listOf("悬浮控件", "顶栏底栏", "我的"))
        val upgraded = Config(mutableMapOf("HOME_GLASS_BOTTOM_BAR" to true))
        check(!Config().b("HOME_GLASS_TOP_BAR") && !upgraded.b("HOME_GLASS_TOP_BAR"))
        check(!Config().with("HOME_GLASS_TOP_BAR", true).b("HOME_GLASS_BOTTOM_BAR"))
        check(SettingsPages.path("悬浮控件") == "外观 › 悬浮控件")
        check(SettingsPages.requiredMaster("悬浮控件") == null)
        val options = listOf("HOME_GLASS_ICON_STYLE", "HOME_GLASS_CUSTOM_ITEMS", "HOME_GLASS_ITEMS",
            "HOME_GLASS_ACTION", "HOME_GLASS_ACTION_COLOR_MODE", "HOME_GLASS_ACTION_COLOR")
        check(SettingsPages.groups("悬浮控件").first().keys ==
            listOf("HOME_GLASS_TOP_BAR", "HOME_GLASS_BOTTOM_BAR") +
            listOf("VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR"))
        val advancedPage = "主界面底栏高级设置"
        val link = SettingsPages.groups("悬浮控件").first().links.single()
        check(link.page == advancedPage && link.title == advancedPage && link.enabledBy == "HOME_GLASS_BOTTOM_BAR")
        check(SettingsPages.requiredMaster(advancedPage) == link.enabledBy)
        check(SettingsPages.groups(advancedPage).flatMap { it.keys } == options)
        check(SettingsPages.path(advancedPage) == "外观 › 悬浮控件 › 主界面底栏高级设置")
        val custom = upgraded.with("HOME_GLASS_CUSTOM_ITEMS", true).with("HOME_GLASS_ACTION_COLOR_MODE", "custom")
        val disabled = custom.with("HOME_GLASS_BOTTOM_BAR", false)
        for (key in options) {
            check(SettingsSearch.entries().single { it.field.key == key }.page == advancedPage)
            check(SettingsPages.floatingTabDisabled(disabled, key))
            check(!SettingsPages.floatingTabDisabled(custom, key))
        }
        check(SettingsPages.floatingTabDisabled(upgraded, "HOME_GLASS_ITEMS"))
        check(SettingsPages.floatingTabDisabled(upgraded, "HOME_GLASS_ACTION_COLOR"))
        check(SettingsPages.floatingTabDisabled(custom.with("HOME_GLASS_ACTION", "none"), "HOME_GLASS_ACTION_COLOR_MODE"))
        for (config in listOf(custom, disabled)) {
            check(BottomBarPolicy.showLabels(config))
            check(!BottomBarPolicy.showLabels(config.with("HOME_GLASS_DISPLAY", "icons")))
        }
        check(SettingsPages.links("悬浮控件") == listOf(link))
        check(upgraded.s("HOME_GLASS_DISPLAY") == "both")
        check(upgraded.with("HOME_GLASS_DISPLAY", "icons").s("HOME_GLASS_DISPLAY") == "icons")
        check(runCatching { upgraded.with("HOME_GLASS_DISPLAY", "invalid") }.isFailure)
        check("search" in BottomBarPolicy.actionKeys() && "search" !in BottomBarPolicy.KEYS)
        check(!FloatingActionStyle.disabled(upgraded.with("HOME_GLASS_ACTION", "search"), "HOME_GLASS_ACTION_COLOR_MODE"))
        val floating = SettingsPages.groups("悬浮控件")
        check(floating.map { it.title } == listOf("悬浮控件", "外观设置"))
        check(floating[1].keys == listOf("HOME_GLASS_COLOR_MODE", "HOME_GLASS_COLOR",
            "HOME_FLOATING_GLASS_EFFECTS", SoftGlassParameters.KEY))
        check(SettingsPages.groups("顶栏底栏").take(2).flatMap { it.keys } == listOf(TopBackground.KEY, "HOME_GLASS_DISPLAY"))
        for (position in listOf(0f, .5f, 1f)) {
            check(TopBackground.erase(TopBackground.ALL, position) == 255)
            check(TopBackground.erase(TopBackground.OFF, position) == 0)
        }
        check(TopBackground.erase(TopBackground.PARTIAL, 0f) == 0)
        check(TopBackground.erase(TopBackground.PARTIAL, .5f) == 128)
        check(TopBackground.erase(TopBackground.PARTIAL, 1f) == 255)
        check(Config().s(TopBackground.KEY) == "off" && upgraded.s(TopBackground.KEY) == "off")
        for (mode in listOf("all", "partial")) {
            val selected = upgraded.with(TopBackground.KEY, mode)
            check(selected.s(TopBackground.KEY) == mode && !selected.b("HOME_GLASS_TOP_BAR"))
        }
        check(runCatching { upgraded.with(TopBackground.KEY, "invalid") }.isFailure)
        check(FloatingActionStyle.disabled(upgraded.with("HOME_GLASS_ACTION", "none"), "HOME_GLASS_ACTION_COLOR_MODE"))
        check(FloatingActionStyle.disabled(upgraded, "HOME_GLASS_ACTION_COLOR"))
        check(!FloatingActionStyle.disabled(upgraded.with("HOME_GLASS_ACTION_COLOR_MODE", "custom"), "HOME_GLASS_ACTION_COLOR"))
        check(SettingsPages.categories.filter { it.group == "系统" }.map { it.title } == listOf("系统栏", "媒体通知"))
        check(SettingsPages.categories.filter { it.group == "优化" }.map { it.title } == listOf("视频", "直播", "弹幕", "评论区"))
        check(SettingsPages.categories.single { it.page == "顶栏底栏" }.summary == "顶栏背景 • 显示模式 • 滑动收起")
        fun depth(page: String): Int = if (page == "home") 1 else SettingsPages.parent(page)?.let { depth(it) + 1 } ?: 2
        check(pages.all { depth(it) <= 3 }) { "Feature parameters must not create fourth-level pages" }
        val controls = pages.flatMap { page -> SettingsPages.groups(page).flatMap { it.keys } }
        val allFields = pages.flatMap { SettingsPages.groups(it) }.flatMap { it.fields }
        check(allFields.size == allFields.distinctBy { it.key }.size)
        check(allFields.toSet() == Config.FIELDS.toSet())
        val speed = allFields.single { it.visibility == Config.Visibility.INTERNAL }
        check(speed.key == "PLAYER_LONG_PRESS_SPEED" && SettingsPages.pageFor(speed) == "视频播放")
        check(!SettingsPages.visible(speed, true, speed.key))
        check(SettingsSearch.entries().none { it.field.key == speed.key })
        check(Config(Config().values).values == Config().values)
        val fields = Config.FIELDS.filterNot { it.key == "PLAYER_LONG_PRESS_SPEED" }
        val schema = fields.map { it.key }
        check(controls.distinct() == controls && controls.toSet() == schema.toSet())
        check(!SettingsPages.visible(speed, true, speed.key))
        check(SettingsSearch.entries().none { it.field.key == "PLAYER_LONG_PRESS_SPEED" })
        fields.forEach { field ->
            val page = SettingsPages.pageFor(field)
            check(page in pages)
            check(SettingsSearch.entries().single { it.field.key == field.key }.page == page)
            check(SettingsPages.groups(page).sumOf { it.keys.count { key -> key == field.key } } == 1)
        }
        val features = mapOf(
            "LIVE_MEDAL" to "粉丝勋章设置", "ENABLED" to "弹幕合并设置", CommentFilter.ENABLED to "评论过滤设置")
        for ((master, destination) in features) {
            val parent = SettingsPages.pageFor(Config.FIELDS.single { it.key == master })
            val card = SettingsPages.groups(parent).single { master in it.keys }
            check(card.links.single().let { it.page == destination && it.title == card.title + "具体设置" })
            check(SettingsPages.parent(destination) == parent && depth(destination) == 3)
            check(SettingsPages.links(destination).isEmpty())
            check(SettingsPages.requiredMaster(destination) == master)
        }
        val playback = SettingsPages.groups("视频播放").single { it.title == "倍速" }
        check(playback.links.isEmpty() && "长按倍速设置" !in pages)
        check(playback.keys == listOf("PLAYER_TRIPLE_SPEED_MENU", "PLAYER_LONG_PRESS_SPEED_VALUE", "PLAYER_LONG_PRESS_SPEED_LOCK", "PLAYER_SPEED_TIP"))
        val interactions = SettingsPages.groups("视频播放").single { it.title == "视频交互" }
        check(interactions.keys == listOf("FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE", "STORY_DISABLE_LONG_PRESS_MENU"))
        check(SettingsPages.groups("媒体通知").single().keys == listOf("LIVE_MEDIA_NOTIFICATION", MediaIslandShare.SETTING))
        for ((query, key) in listOf("系统媒体通知" to "LIVE_MEDIA_NOTIFICATION", "超级岛拖拽分享" to MediaIslandShare.SETTING)) {
            val entry = SettingsSearch.find(query).first()
            check(entry.field.key == key && entry.category == "系统 › 媒体通知")
        }
        check(SettingsPages.path("导航栏适配说明") == "系统 › 系统栏 › 导航栏适配说明")
        for ((page, master, parameter) in listOf(
            Triple("顶栏底栏", "HOME_CUSTOM_BOTTOM_BAR", "HOME_BOTTOM_ITEMS"),
            Triple("视频播放", "FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE")
        )) {
            val card = SettingsPages.groups(page).single { master in it.keys }
            check(parameter in card.keys && card.links.isEmpty())
            check(SettingsSearch.entries().single { it.field.key == parameter }.page == page)
        }
        check("原生底栏设置" !in pages && "全屏手势设置" !in pages)
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "APP_THEME" }) == "home")
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "DANMAKU_AIRBORNE" }) == "弹幕合并")
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "REPORT_STATS" }) == "弹幕合并设置")
        check(SettingsPages.path("弹幕合并设置") == "优化 › 弹幕 › 弹幕合并设置")
        check(SettingsPages.path("评论过滤设置") == "优化 › 评论区 › 评论过滤设置")
        check(SettingsPages.path("运行诊断") == "模块 › 运行诊断")
        check(SettingsPages.groups("运行诊断").isEmpty())
        for (key in listOf("ADVANCED_USER", "REPORT_STATS", "REPORT_DETAILS", "THRESHOLD"))
            check(SettingsPages.visible(Config.FIELDS.single { it.key == key }, false, null))
        val advanced = Config.FIELDS.single { it.key == "MAX_DIST" }
        check(!SettingsPages.visible(advanced, false, null))
        check(SettingsPages.visible(advanced, true, null) && SettingsPages.visible(advanced, false, "MAX_DIST"))
        check(SettingsSearch.find("我的 列表").single().page == "我的")
        check(SettingsSearch.find("长按播放倍数").first().page == "视频播放")
        val draft = SettingsDraft(Config())
        draft.edit("HOME_GLASS_BOTTOM_BAR", true)
        draft.edit("HOME_GLASS_ICON_STYLE", "bilibili_default")
        pages.forEach { SettingsPages.groups(it) }
        check(draft.dirty() && !draft.committed().b("HOME_GLASS_BOTTOM_BAR"))
        draft.discard()
        check(!draft.dirty() && draft.current().values == Config().values)
        println("User layout: all ${schema.size} fields unique, feature switch/detail cards, three-level depth, prerequisites, search and drafts verified")
    }
}
