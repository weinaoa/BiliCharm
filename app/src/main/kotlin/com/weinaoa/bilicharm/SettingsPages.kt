/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Feature cards keep small settings inline; search uses the same page tree. */
internal object SettingsPages {
    data class Category(val page: String, val title: String, val summary: String, val icon: String, val group: String)
    data class Link(val page: String, val title: String, val summary: String, val enabledBy: String? = null)
    data class Section(val title: String, val fields: List<Config.Field>, val links: List<Link> = emptyList()) {
        val visibleFields = fields.filterNot { it.visibility == Config.Visibility.INTERNAL }
        val keys = visibleFields.map { it.key }
    }
    val categories = listOf(
        Category("悬浮控件", "悬浮控件", "顶栏 • 底栏 • 背景材质", "appearance", "外观"),
        Category("顶栏底栏", "顶栏底栏", "顶栏背景 • 显示模式 • 滑动收起", "home", "外观"),
        Category("我的", "我的", "页面样式", "mine", "外观"),
        Category("系统栏", "系统栏", "状态栏沉浸 • 导航栏沉浸", "appearance", "系统"),
        Category("媒体通知", "媒体通知", "系统媒体通知 • 超级岛拖拽分享", "live", "系统"),
        Category("视频播放", "视频", "首页推荐 • 倍速 • 视频交互", "playback", "优化"),
        Category("直播", "直播", "直播交互 • 组件隐藏 • 粉丝勋章", "live", "优化"),
        Category("弹幕合并", "弹幕", "弹幕合并 • 时间跳转 • 帧率", "danmaku", "优化"),
        Category("评论区", "评论区", "时间显示 • 评论过滤", "comment", "优化"),
        Category("配置备份", "配置备份", "导入 • 导出", "backup", "模块"),
        Category("运行诊断", "运行诊断", "运行状态 • 日志", "diagnostics", "模块"),
        Category("更新", "更新", "检查更新 • 忽略更新", "update", "模块"),
        Category("关于", "关于", "版本 • 图标 • 项目信息", "about", "模块")
    )

    private fun toggle(key: String, label: String, help: String) = Config.Field(key, label, false, 0, 0, help)
    private fun number(key: String, label: String, value: Int, min: Int, max: Int, help: String) =
        Config.Field(key, label, value, min, max, help)
    private fun text(key: String, label: String, value: String, help: String) = Config.Field(key, label, value, 0, 0, help)

    private fun advanced(field: Config.Field) = field.copy(visibility = Config.Visibility.ADVANCED)

    private fun section(title: String, vararg fields: Config.Field, links: List<Link> = emptyList()) =
        Section(title, fields.toList(), links)

    private fun feature(title: String, page: String, summary: String, master: Config.Field) =
        section(title, master, links = listOf(Link(page, "${title}具体设置", summary, master.key)))

    const val FLOATING_TABS = "主界面底栏高级设置"
    const val BACK_TO_TOP = "回顶按钮高级设置"

    fun floatingTabDisabled(config: Config, key: String): Boolean =
        !config.b("HOME_GLASS_BOTTOM_BAR") || (key == "HOME_GLASS_ITEMS" && !config.b("HOME_GLASS_CUSTOM_ITEMS"))

    private val sections = linkedMapOf(
        "home" to listOf(
            section("模块",
                text("APP_THEME", "界面主题", "system", "仅改变模块界面的外观"),
                text("APP_LANGUAGE", "界面语言", "zh-CN", "简体中文、繁體中文、English；保存并重启后生效"))
        ),
        "悬浮控件" to listOf(
            section("悬浮控件",
                toggle("HOME_GLASS_TOP_BAR", "首页顶栏", "首页悬浮顶栏"),
                toggle("HOME_GLASS_BOTTOM_BAR", "主界面底栏", "主界面悬浮导航栏"),
                toggle("VIDEO_GLASS_TOP_BAR", "视频详情顶栏", "简介与评论、弹幕控件分为两个悬浮胶囊"),
                toggle("VIDEO_GLASS_BOTTOM_BAR", "视频评论底栏", "视频评论、回复及 Story 评论"),
                toggle("DYNAMIC_GLASS_BOTTOM_BAR", "动态详情底栏", "动态正文、评论及回复"),
                toggle(BackToTop.KEY, "回顶按钮", "离开顶部一段距离后，上下滑动均可显示，停滑后自动隐藏"),
                links = listOf(
                    Link(FLOATING_TABS, FLOATING_TABS, "图标、入口顺序与独立按钮", "HOME_GLASS_BOTTOM_BAR"),
                    Link(BACK_TO_TOP, BACK_TO_TOP, "调整水平和垂直位置", BackToTop.KEY)
                )),
            section("外观设置",
                text("HOME_GLASS_COLOR_MODE", "强调颜色", "pink", "用于悬浮控件的选中状态、独立按钮背景和消息角标"),
                text("HOME_GLASS_COLOR", "自定义颜色", "#FB7299", "用调色盘或 #RRGGBB 色号选择颜色")
                    .copy(visibility = Config.Visibility.INTERNAL),
                toggle("HOME_FLOATING_GLASS_EFFECTS", "柔光玻璃材质", "需 Android 13+"),
                text(SoftGlassParameters.KEY, "柔光玻璃参数", "", "调节与预览"))
        ),
        BACK_TO_TOP to listOf(
            section("按钮位置",
                number(BackToTop.X, "水平位置", 50, 0, 100, "从左到右"),
                number(BackToTop.Y, "垂直位置", 0, 0, 100, "从底栏上方向上移动"))
        ),
        FLOATING_TABS to listOf(
            section("图标与入口",
                text("HOME_GLASS_ICON_STYLE", "悬浮底栏图标", "hypermodifier", "选择 B 站默认图标、B 站当前图标（含装扮）或 HyperModifier 图标；入口名称保持 B 站原文，发布按钮统一使用加号"),
                toggle("HOME_GLASS_CUSTOM_ITEMS", "自定义悬浮底栏入口", "单独配置悬浮入口与顺序"),
                text("HOME_GLASS_ITEMS", "悬浮入口与顺序", BottomBarPolicy.DEFAULT, "至少保留两个页面，独立按钮不重复显示")),
            section("独立按钮",
                text("HOME_GLASS_ACTION", "右侧独立按钮", "publish", "在右侧单独显示搜索或已有入口"))
        ),
        "顶栏底栏" to listOf(
            section("首页顶栏",
                text(TopBackground.KEY, "去除顶栏背景", TopBackground.OFF, "可全部去除首页装扮背景，或保留上方并向下渐隐，需 Android 13+")),
            section("主界面底栏",
                text("HOME_GLASS_DISPLAY", "显示模式", "both", "选择主界面底栏是否显示图标下方的文字")),
            section("滑动收起",
                toggle("HOME_HIDE_BOTTOM_BAR", "滑动时收起底栏", "主界面与详情页上滑收起，下滑恢复")),
            section("原生底栏",
                toggle("HOME_CUSTOM_BOTTOM_BAR", "自定义原生底栏", "调整入口与顺序，关闭后恢复原排列"),
                text("HOME_BOTTOM_ITEMS", "原生入口与顺序", BottomBarPolicy.DEFAULT, "选择已有入口，至少保留两个页面"))
        ),
        "我的" to listOf(
            section("页面样式",
                text(MinePageStyle.KEY, "修改我的页面样式", "original", "将“我的”页面服务入口改为按钮或列表；跟随原样式时保留客户端布局，保存并重启生效"))
        ),
        "系统栏" to listOf(
            section("状态栏",
                toggle("IMMERSIVE_STATUS_BAR", "沉浸状态栏", "视频与直播延伸至顶部，控件自动避让"),
                toggle("STATUS_BAR_PROTECTION", "状态栏渐变保护", "提高状态栏图标对比度，关闭后透明")),
            section("导航栏",
                toggle("NAVIGATION_EDGE_TO_EDGE", "沉浸导航栏", "背景延伸至小白条后，按钮保留安全距离"),
                links = listOf(Link("导航栏适配说明", "适配说明", "支持的页面与底部安全距离")))
        ),
        "媒体通知" to listOf(
            section("媒体通知",
                toggle("LIVE_MEDIA_NOTIFICATION", "系统媒体通知", "直播后台播放使用系统媒体卡片"),
                toggle(MediaIslandShare.SETTING, "超级岛拖拽分享", "从媒体岛拖出视频或直播间链接；直播需开启系统媒体通知；需HyperOS 4"))
        ),
        "视频播放" to listOf(
            section("首页推荐",
                toggle(RecommendationHistory.KEY, "刷新后保留旧推荐", "连续刷新后，往下翻过「刚刚看到这里」即可继续浏览之前的推荐")),
            section("倍速",
                toggle("PLAYER_TRIPLE_SPEED_MENU", "倍速菜单增加 3.0 倍", "仅在原菜单缺少 3.0 倍时补充，关闭后保留原有档位"),
                // The speed picker updates this switch together with the selected value.
                Config.Field("PLAYER_LONG_PRESS_SPEED", "自定义长按倍速", false, 0, 0, "长按加速，松手恢复原倍速", visibility = Config.Visibility.INTERNAL),
                number("PLAYER_LONG_PRESS_SPEED_VALUE", "长按播放倍数", 300, 150, 500, "可跟随 B 站默认倍速，或选择 1.5～5.0 倍"),
                toggle("PLAYER_LONG_PRESS_SPEED_LOCK", "长按上滑锁定倍速", "长按上滑锁定倍速，再长按下滑恢复原始倍速"),
                toggle("PLAYER_SPEED_TIP", "长按提示显示具体倍数", "在长按提示中显示当前倍数")),
            section("视频交互",
                toggle("FULLSCREEN_GESTURE", "滑动切换全屏", "播放器中部位置上滑全屏，下滑退出；直播需禁止上下滑切房"),
                toggle("FULLSCREEN_GESTURE_REVERSE", "反转全屏手势方向", "下滑进入全屏，上滑退出"),
                toggle("STORY_DISABLE_LONG_PRESS_MENU", "屏蔽 Story 长按菜单", "保留右上角三点菜单。开启长按上滑锁定倍速后，上半屏也能锁定和恢复倍速"))
        ),
        "直播" to listOf(
            section("直播交互",
                toggle("LIVE_SC_PANEL", "SC 面板", "查看醒目留言记录"),
                toggle("LIVE_DISABLE_VERTICAL_SWIPE", "禁止上下滑切换直播间", "关闭滑动切房，保留弹幕列表滚动"),
                toggle("LIVE_DISABLE_MORE_DRAWER", "禁止左滑打开更多直播", "禁止左滑入口，仍可点击打开更多直播"),
                toggle("LIVE_FULLSCREEN_PINCH", "直播全屏双指缩放", "双指缩放直播画面，松手后保持大小。轻点画面，选择「还原屏幕」恢复原大小和位置"),
                toggle("LIVE_TABLET_DIRECT_FULLSCREEN", "平板直播直接全屏", "进入全屏时自动收起右侧弹幕区，仍可手动展开"),
                toggle("LIVE_TABLET_LEVELS", "播放器亮度和音量调节", "在直播画面左侧上下滑调节亮度，右侧上下滑调节音量")),
            section("直播间布局",
                toggle(LiveNameFit.MARQUEE, "主播昵称走马灯", ""),
                toggle("LIVE_FULLSCREEN_BUTTON_SYNC", "全屏按钮随弹幕按钮显隐", "点击直播画面时两个按钮一起显示或隐藏，控制栏自动收起时也一起隐藏"),
                toggle("LIVE_DANMAKU_BUTTON_FIX", "修复弹幕按钮错位", "退出全屏后，让直播播放器的弹幕按钮紧挨全屏按钮"),
                toggle(LiveComponent.ENABLED, "直播间组件隐藏", "关闭后恢复显示，保留已选组件"),
                text(LiveComponent.ITEMS, "选择隐藏组件", "", "勾选要隐藏的直播间组件")),
            feature("粉丝勋章", "粉丝勋章设置", "点赞数量与点赞后刷新",
                toggle("LIVE_MEDAL", "显示点亮勋章入口", "直播间顶部显示点赞入口"))
        ),
        "粉丝勋章设置" to listOf(
            section("点亮勋章",
                number("LIVE_MEDAL_COUNT", "每次提交的点赞数", 50, 1, 3000, "点亮勋章时使用，默认 50 次"),
                toggle("LIVE_MEDAL_AUTO_REFRESH", "点赞后刷新直播间", "点赞成功后重进直播间，更新勋章"))
        ),
        "弹幕合并" to listOf(
            section("弹幕显示",
                text(DanmakuFps.KEY, "弹幕帧率（实验）", DanmakuFps.DEFAULT, "适用于视频和直播")),
            feature("弹幕合并", "弹幕合并设置", "匹配规则、显示样式与处理统计",
                toggle("ENABLED", "弹幕合并总开关", "合并重复弹幕")),
            section("弹幕时间跳转",
                toggle("DANMAKU_AIRBORNE", "弹幕时间跳转（空降）", "点击带下划线的时间点，跳到对应进度"))
        ),
        "弹幕合并设置" to listOf(
            section("设置模式",
                toggle("ADVANCED_USER", "显示高级设置", "收起时仍使用已保存的高级参数")),
            section("合并规则",
                number("THRESHOLD", "合并时间窗口（秒）", 20, -1, 180, "与组内最早弹幕的最大时间差；0 仅合并同一时刻，-1 停止合并"),
                toggle("FUZZY", "合并相似文本", "关闭后仅合并整理后相同的文本"),
                advanced(number("MAX_DIST", "字符差异上限", 5, 0, 20, "字符出现次数的差异；越大越宽松，0 关闭此项及拼音匹配")),
                advanced(number("MAX_COSINE", "相似度下限（%）", 45, 0, 1000, "越低越宽松；大于 100 关闭此项匹配")),
                advanced(toggle("TRIM_PINYIN", "按拼音匹配", "忽略声调；需启用相似匹配且字符差异上限大于 0")),
                advanced(toggle("SAFE_FUZZY", "减少语义误合并", "跳过不足 6 字、数字或否定词不同的相似文本")),
                advanced(number("CANDIDATE_LIMIT", "相似匹配检查上限", 512, 32, 4096, "每条最多检查的候选组数；降低可提速，也可能漏合并"))),
            section("文字整理",
                advanced(toggle("TRIM_ENDING", "忽略末尾标点", "让“好看”和“好看！”可以匹配")),
                advanced(toggle("TRIM_SPACE", "整理空格", "合并连续空格，去除中文字符间的空格")),
                advanced(toggle("TRIM_WIDTH", "统一全角与半角", "减少字母、数字及部分标点的宽度差异"))),
            section("处理范围",
                advanced(toggle("CROSS_MODE", "合并不同位置弹幕", "允许滚动、顶部和底部弹幕互相合并")),
                advanced(toggle("PROC_TYPE4", "处理底部固定弹幕", "关闭后保留这类弹幕原样")),
                advanced(toggle("PROC_TYPE7", "处理高级弹幕", "只处理模式 7 的文本，保留坐标与动画")),
                advanced(toggle("PROC_POOL1", "处理字幕池弹幕", "字幕可能依赖精确时序，默认关闭"))),
            section("屏蔽与保留",
                advanced(text("BLACKLIST", "屏蔽规则（黑名单）", "", "每行一个正则；关键词可写 literal:关键词，忽略大小写")),
                advanced(text("WHITELIST", "保留规则（白名单）", "", "每行一个正则，保留原文与样式；同时命中黑名单仍会屏蔽"))),
            section("文本替换",
                advanced(text("FORCELIST", "文本替换规则", "", "每行“正则 => 替换文本”，箭头两侧留空格；支持 \$1、\$&、\$\$")),
                advanced(toggle("FORCELIST_CONTINUE_ON_MATCH", "连续应用替换规则", "命中后继续处理；关闭时仅用首条命中规则")),
                advanced(toggle("FORCELIST_APPLY_SINGULAR", "替换未合并弹幕", "关闭时单条弹幕显示原文，替换仍用于匹配"))),
            section("条数标记",
                text("DANMU_MARK", "条数标记位置", "off", "在文字前、后显示，或关闭"),
                text("MARK_STYLE", "条数标记样式", "round", "选择标记的显示形式"),
                advanced(number("MARK_THRESHOLD", "条数标记门槛", 1, 1, 30000, "条数大于此值才显示；设为 2 时从 3 条开始"))),
            section("字号与位置",
                toggle("ENLARGE", "放大热门合并弹幕", "合并超过 5 条时放大，受字号上限限制"),
                advanced(number("MAX_FONT", "放大字号上限", 50, 25, 200, "限制主动放大的字号，不缩小原有大字")),
                advanced(toggle("MODE_ELEVATION", "优先保留固定位置", "混合位置合并时，依次优先底部、顶部、滚动")),
                advanced(number("REPRESENTATIVE_PERCENT", "代表位置（%）", 0, 0, 100, "选取组内成员的时间与样式；0 最早，100 最晚"))),
            section("弹幕密度",
                advanced(number("SHRINK_THRESHOLD", "缩小文字的密度门槛", 0, 0, 2000, "估算密度超过此值时缩小；越低越易触发，0 关闭")),
                advanced(number("DROP_THRESHOLD", "减少弹幕的密度门槛", 0, 0, 2000, "估算密度超过此值时省略部分弹幕；0 关闭")),
                advanced(number("SCROLL_THRESHOLD", "固定弹幕转滚动门槛", 0, 0, 5000, "估算宽度超过此值时转为滚动；非屏幕像素，0 关闭")),
                advanced(toggle("TAKEOVER_AIJUDGE", "提高已处理弹幕权重", "权重至少设为 10，供 B 站智能屏蔽参考"))),
            section("处理统计",
                toggle("REPORT_STATS", "记录处理统计", "记录数量与耗时，重复请求重复计数"),
                toggle("REPORT_DETAILS", "保存最近合并明细", "需开启统计，保留最近响应的最多 20 组文本"))
        ),
        "评论区" to listOf(
            section("时间显示",
                toggle("COMMENT_PRECISE_TIME", "评论区时间精确显示", "时间显示到秒；一小时内保留原格式，今天省日期、今年省年份")),
            feature("评论过滤", "评论过滤设置", "用户、正文、类型、等级与免过滤条件",
                toggle(CommentFilter.ENABLED, "启用评论过滤", "过滤视频、动态和楼中楼评论，免过滤条件优先"))
        ),
        "评论过滤设置" to CommentFilterOptions.groups,
        "更新" to listOf(
            section("版本提醒",
                text("IGNORED_UPDATE", "忽略更新", "", "只忽略选定版本，之后的新版本仍可检查"))
        ),
        "关于" to listOf(
            section("桌面图标",
                toggle("HIDE_LAUNCHER_ICON", "隐藏图标", "隐藏桌面入口，仍可从 B 站设置进入"))
        ),
    )

    val fields = sections.values.flatten().flatMap { it.fields }
    val visibleFields = sections.values.flatten().flatMap { it.visibleFields }
    private val pageByKey = buildMap {
        for ((page, groups) in sections) for (group in groups) for (field in group.fields) {
            val key = field.key
            check(put(key, page) == null) { "重复配置项 $key" }
        }
    }

    fun groups(page: String): List<Section> = sections[page].orEmpty()
    fun links(page: String): List<Link> = groups(page).flatMap { it.links }
    fun parent(page: String): String? = if (page == "功能检测") "运行诊断" else
        sections.entries.firstOrNull { (_, groups) -> groups.any { group -> group.links.any { it.page == page } } }?.key
    fun requiredMaster(page: String): String? = parent(page)?.let { links(it).singleOrNull { link -> link.page == page }?.enabledBy }
    fun title(page: String): String = if (page == "home") "模块" else categories.firstOrNull { it.page == page }?.title ?: page
    fun path(page: String): String = parent(page)?.let { "${path(it)} › ${title(page)}" }
        ?: categories.firstOrNull { it.page == page }?.let { "${it.group} › ${it.title}" } ?: title(page)
    fun allPages(): List<String> = (listOf("home", "功能检测") + categories.map { it.page } + sections.values.flatten().flatMap { it.links }.map { it.page }).distinct()
    fun pageFor(field: Config.Field): String = pageByKey.getValue(field.key)
    fun visible(field: Config.Field, advanced: Boolean, searchTarget: String?): Boolean =
        when (field.visibility) {
            Config.Visibility.NORMAL -> true
            Config.Visibility.ADVANCED -> advanced || field.key == searchTarget
            Config.Visibility.INTERNAL -> false
        }
}
