/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Feature cards keep small settings inline; search uses the same page tree. */
internal object SettingsPages {
    data class Category(val page: String, val title: String, val summary: String, val icon: String, val group: String)
    data class Link(val page: String, val title: String, val summary: String, val enabledBy: String? = null)
    data class Section(val title: String, val keys: List<String>, val links: List<Link> = emptyList())
    val categories = listOf(
        Category("柔光玻璃", "柔光玻璃", "背景材质 • 顶栏 • 悬浮底栏", "appearance", "外观"),
        Category("底栏", "底栏", "滑动收起 • 原生底栏", "home", "外观"),
        Category("我的", "我的", "页面样式", "mine", "外观"),
        Category("系统栏", "系统栏", "状态栏沉浸 • 导航栏沉浸", "appearance", "系统"),
        Category("媒体通知", "媒体通知", "系统媒体通知 • 超级岛拖拽分享", "live", "系统"),
        Category("视频播放", "视频", "倍速 • 全屏手势", "playback", "优化"),
        Category("直播", "直播", "直播交互 • 粉丝勋章", "live", "优化"),
        Category("弹幕合并", "弹幕", "弹幕合并 • 弹幕时间跳转", "danmaku", "优化"),
        Category("评论区", "评论区", "时间显示 • 评论过滤", "comment", "优化"),
        Category("配置备份", "配置备份", "导入 • 导出", "backup", "模块"),
        Category("运行诊断", "运行诊断", "运行状态 • 日志", "diagnostics", "模块"),
        Category("更新", "更新", "检查更新 • 忽略更新", "update", "模块"),
        Category("关于", "关于", "版本 • 图标 • 项目信息", "about", "模块")
    )
    private fun section(title: String, vararg keys: String) = Section(title, keys.toList())
    private fun feature(title: String, key: String, page: String, summary: String) =
        Section(title, listOf(key), listOf(Link(page, "${title}具体设置", summary, key)))
    private val sections = linkedMapOf(
        "home" to listOf(section("模块", "APP_THEME", "APP_LANGUAGE")),
        "更新" to listOf(section("版本提醒", "IGNORED_UPDATE")),
        "关于" to listOf(section("桌面图标", "HIDE_LAUNCHER_ICON")),
        "系统栏" to listOf(section("状态栏", "IMMERSIVE_STATUS_BAR", "STATUS_BAR_PROTECTION"),
            Section("导航栏", listOf("NAVIGATION_EDGE_TO_EDGE"), listOf(Link("导航栏适配说明", "适配说明", "支持的页面与底部安全距离")))),
        "媒体通知" to listOf(section("媒体通知", "LIVE_MEDIA_NOTIFICATION", MediaIslandShare.SETTING)),
        "柔光玻璃" to listOf(
            section("柔光玻璃材质", "HOME_FLOATING_GLASS_EFFECTS", SoftGlassParameters.KEY),
            section("顶栏", "HOME_GLASS_TOP_BAR", TopBackground.KEY),
            feature("悬浮底栏", "HOME_GLASS_BOTTOM_BAR", "悬浮底栏设置", "图标、入口与配色")),
        "底栏" to listOf(section("滑动收起", "HOME_HIDE_BOTTOM_BAR"),
            section("原生底栏", "HOME_CUSTOM_BOTTOM_BAR", "HOME_BOTTOM_ITEMS")),
        "悬浮底栏设置" to listOf(
            section("图标", "HOME_GLASS_ICON_STYLE"),
            section("入口与按钮", "HOME_GLASS_CUSTOM_ITEMS", "HOME_GLASS_ITEMS", "HOME_GLASS_ACTION"),
            section("选中颜色", "HOME_GLASS_COLOR_MODE", "HOME_GLASS_COLOR"),
            section("独立按钮颜色", "HOME_GLASS_ACTION_COLOR_MODE", "HOME_GLASS_ACTION_COLOR")),
        "我的" to listOf(section("页面样式", MinePageStyle.KEY)),
        "视频播放" to listOf(section("倍速", "PLAYER_TRIPLE_SPEED_MENU",
            "PLAYER_LONG_PRESS_SPEED_VALUE", "PLAYER_LONG_PRESS_SPEED_LOCK", "PLAYER_SPEED_TIP"),
            section("全屏手势", "FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE")),
        "直播" to listOf(section("直播交互", "LIVE_DISABLE_VERTICAL_SWIPE", "LIVE_DISABLE_MORE_DRAWER"),
            feature("粉丝勋章", "LIVE_MEDAL", "粉丝勋章设置", "点赞数量与点赞后刷新")),
        "粉丝勋章设置" to listOf(section("点亮勋章", "LIVE_MEDAL_COUNT", "LIVE_MEDAL_AUTO_REFRESH")),
        "弹幕合并" to listOf(feature("弹幕合并", "ENABLED", "弹幕合并设置", "匹配规则、显示样式与处理统计"),
            section("弹幕时间跳转", "DANMAKU_AIRBORNE")),
        "弹幕合并设置" to listOf(section("设置模式", "ADVANCED_USER"),
            section("合并规则", "THRESHOLD", "FUZZY", "MAX_DIST", "MAX_COSINE", "TRIM_PINYIN", "SAFE_FUZZY", "CANDIDATE_LIMIT"),
            section("文字整理", "TRIM_ENDING", "TRIM_SPACE", "TRIM_WIDTH"),
            section("处理范围", "CROSS_MODE", "PROC_TYPE4", "PROC_TYPE7", "PROC_POOL1"),
            section("屏蔽与保留", "BLACKLIST", "WHITELIST"),
            section("文本替换", "FORCELIST", "FORCELIST_CONTINUE_ON_MATCH", "FORCELIST_APPLY_SINGULAR"),
            section("条数标记", "DANMU_MARK", "MARK_STYLE", "MARK_THRESHOLD"),
            section("字号与位置", "ENLARGE", "MAX_FONT", "MODE_ELEVATION", "REPRESENTATIVE_PERCENT"),
            section("弹幕密度", "SHRINK_THRESHOLD", "DROP_THRESHOLD", "SCROLL_THRESHOLD", "TAKEOVER_AIJUDGE"),
            section("处理统计", "REPORT_STATS", "REPORT_DETAILS")),
        "评论区" to listOf(section("时间显示", "COMMENT_PRECISE_TIME"),
            feature("评论过滤", CommentFilter.ENABLED, "评论过滤设置", "用户、正文、类型、等级与免过滤条件")),
        "评论过滤设置" to listOf(
            section("用户黑名单", CommentFilterOptions.UID_ON, CommentFilterOptions.UIDS, CommentFilterOptions.NAME_ON, CommentFilterOptions.NAMES),
            section("正文关键词", CommentFilterOptions.TEXT_ON, CommentFilterOptions.TEXT),
            section("评论类型", CommentFilterOptions.CALL_AI, CommentFilterOptions.AI, CommentFilterOptions.ADS, CommentFilterOptions.EMOJI, CommentFilterOptions.ONLY_AT, CommentFilterOptions.ANY_AT, CommentFilterOptions.NO_FACE),
            section("用户等级", CommentFilterOptions.LEVEL_ON, CommentFilterOptions.LEVEL),
            section("UID 白名单", CommentFilterOptions.WHITE_UID_ON, CommentFilterOptions.WHITE_UIDS),
            section("免过滤条件", CommentFilterOptions.UP, CommentFilterOptions.PIN, CommentFilterOptions.ROOT, CommentFilterOptions.SUB, CommentFilterOptions.PICTURES, CommentFilterOptions.LINK, CommentFilterOptions.LIKES, CommentFilterOptions.REPLIES))
    )
    fun groups(page: String): List<Section> = sections[page].orEmpty()
    fun links(page: String): List<Link> = groups(page).flatMap { it.links }
    fun parent(page: String): String? = sections.entries.firstOrNull { (_, groups) -> groups.any { group -> group.links.any { it.page == page } } }?.key
    fun requiredMaster(page: String): String? = parent(page)?.let { links(it).single { link -> link.page == page }.enabledBy }
    fun title(page: String): String = if (page == "home") "模块" else categories.firstOrNull { it.page == page }?.title ?: page
    fun path(page: String): String = parent(page)?.let { "${path(it)} › ${title(page)}" }
        ?: categories.firstOrNull { it.page == page }?.let { "${it.group} › ${it.title}" } ?: title(page)
    fun allPages(): List<String> = (listOf("home") + categories.map { it.page } + sections.values.flatten().flatMap { it.links }.map { it.page }).distinct()
    fun pageFor(field: Config.Field): String = allPages().single { page -> groups(page).any { field.key in it.keys } }
    fun visible(field: Config.Field, advanced: Boolean, searchTarget: String?): Boolean =
        pageFor(field) != "弹幕合并设置" || advanced || field.key == searchTarget ||
            field.key == "ADVANCED_USER" || field.key.startsWith("REPORT_") || Config.simpleField(field.key)
}
