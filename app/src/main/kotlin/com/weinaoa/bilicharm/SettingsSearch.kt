/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.Locale
import java.text.Normalizer

/** Search only the settings schema; user configuration values are never indexed. */
internal object SettingsSearch {
    data class Entry(val field: Config.Field, val page: String, val category: String,
                     val choices: List<String> = emptyList(), val extra: List<String> = emptyList(),
                     val navigation: Boolean = false)

    // Index static UI choices, never saved configuration values or user rules.
    private val keywords = mapOf(
        BackToTop.KEY to "回顶 返回顶部 滚动到顶部 一键回到顶部 刚在看 返回原位 返回刚才位置 back to top restore position",
        LiveComponent.ENABLED to "直播间净化 隐藏组件 精简直播间",
        LiveComponent.ITEMS to "来了 进场特效 进场动画 游戏手柄 进入直播间 进场提示 大家正在点赞 点赞+1 连赞 领电池 游戏广告 游戏推广卡片 全部右侧推广 更多陪玩 " +
            "全站排名 全站第 颜值人气 分区排名 朋友圈 大航海挂件 隐藏全屏按钮 全屏键 全屏图标 原位置点击 " +
            "全站播报 全站礼物播报 礼物广播 跨房送礼 全服公告 跑马灯 点击前往TA的房间 " +
            "隐藏平板弹幕区开关 平板直播 右侧箭头 弹幕区按钮 展开 收起 聊天区 侧栏 LIVE_HIDE_CHAT_TOGGLE",
        MinePageStyle.KEY to "我的页面 样式 服务入口 按钮 宫格 网格 列表 哔哩漫游 BiliRoaming",
        "COMMENT_PRECISE_TIME" to "评论时间 精确时间 时间戳 秒 视频评论 动态评论 楼中楼 回复 IP属地",
        CommentFilter.ENABLED to "屏蔽评论 评论过滤 视频评论 动态评论 楼中楼 @ 提及",
        CommentFilterOptions.TEXT to "评论屏蔽 正文 关键词 关键字词 正则匹配 正则表达式 regex 多行 一行一条 增删改",
        CommentFilterOptions.NAMES to "用户屏蔽 昵称 作者 用户名 关键词 正则 regex 多行 一行一条 增删改",
        CommentFilterOptions.UIDS to "用户黑名单 UID 用户编号 账号 精确屏蔽",
        CommentFilterOptions.WHITE_UIDS to "用户白名单 UID 免过滤 豁免",
        CommentFilterOptions.LEVEL to "等级 低等级 最低等级 0 1 2 3 4 5 6",
        CommentFilterOptions.ONLY_AT to "@ 提及 艾特 只有召唤 纯at",
        CommentFilterOptions.ANY_AT to "@ 提及 艾特 包含召唤",
        CommentFilterOptions.LIKES to "高赞 点赞数 赞数阈值 免过滤 白名单",
        "HOME_GLASS_COLOR_MODE" to "悬浮底栏配色 详情选中颜色 自定义选中颜色 频道 视频简介 评论标签 图标颜色 Monet 系统取色 动态配色 " +
            "自定义独立按钮背景颜色 独立按钮颜色 发布加号 调色盘 色号 游戏 消息角标 关注 红点 未读",
        "HOME_GLASS_ICON_STYLE" to "图标 样式 B站 原图标 HyperModifier Miuix 发布 加号",
        "PLAYER_TRIPLE_SPEED_MENU" to "播放器三倍速 3.0 3倍 视频倍速菜单",
        "PLAYER_LONG_PRESS_SPEED_LOCK" to "长按锁定倍速 上滑锁定 下滑取消 松手恢复1.0 解锁 加速",
        RecommendationHistory.KEY to "首页推荐 刷新 找回 回看 上一次 历史回溯 下滑 旧视频",
        "STORY_DISABLE_LONG_PRESS_MENU" to "Story 竖屏视频 上半屏 长按设置 长按面板 更多菜单 三个点 锁速",
        "PLAYER_LONG_PRESS_SPEED_VALUE" to "长按倍速 自定义长按倍速 长按播放倍速 临时加速 松手恢复",
        "PLAYER_SPEED_TIP" to "倍速播放中 长按倍速提示 具体倍数",
        SoftGlassParameters.KEY to "柔光玻璃 参数 尺寸 宽度 高度 左边距 同步 主页 视频 动态 评论 折射 色散 高光 模糊 抬高 噪点 饱和度 实时预览",
        "HOME_HIDE_BOTTOM_BAR" to "自动隐藏底栏 自动收起底栏 上滑隐藏 下滑恢复 动态正文 动态评论 视频评论 底部导航",
        "HOME_CUSTOM_BOTTOM_BAR" to "底部导航 自定义底部按钮",
        "HOME_BOTTOM_ITEMS" to "底部导航 按钮排序 隐藏入口",
        "HOME_GLASS_BOTTOM_BAR" to "悬浮导航 浮动底栏 首页悬浮底栏",
        "VIDEO_GLASS_TOP_BAR" to "视频悬浮顶栏 简介 评论标签 弹幕输入框 弹幕开关 胶囊",
        "VIDEO_GLASS_BOTTOM_BAR" to "视频评论悬浮底栏 楼中楼",
        "DYNAMIC_GLASS_BOTTOM_BAR" to "动态详情悬浮底栏 动态评论",
        "HOME_FLOATING_GLASS_EFFECTS" to "背景材质 毛玻璃 磨砂 透明 模糊背景 高斯模糊 纯色 总开关",
        "HOME_GLASS_CUSTOM_ITEMS" to "自定义底栏入口",
        "HOME_GLASS_ACTION" to "发布加号 右侧按钮 独立按钮",
        "NAVIGATION_EDGE_TO_EDGE" to "小白条 手势条 底部黑边 全面屏 沉浸式导航栏",
        "IMMERSIVE_STATUS_BAR" to "顶部黑边 顶栏 刘海 时间 电量 沉浸式状态栏",
        "STATUS_BAR_PROTECTION" to "渐变保护 白底视频 状态栏图标 对比度 透明 顶部阴影",
        "APP_THEME" to "夜间模式 暗色 黑色 白色 主题",
        "APP_LANGUAGE" to "语言 介面語言 界面語言 简体 繁體 繁体 English Chinese Traditional language",
        "HIDE_LAUNCHER_ICON" to "隐藏 桌面 图标 launcher icon",
        "IGNORED_UPDATE" to "忽略 更新 版本 update ignore version",
        "FULLSCREEN_GESTURE" to "视频全屏 直播全屏 直播间全屏 上下滑 横屏 竖屏 横屏直播 播放器",
        "LIVE_DISABLE_VERTICAL_SWIPE" to "禁止上下滑切换直播间 禁止切房 关闭切房 禁用切房 滑动切房",
        LiveNameFit.MARQUEE to "直播间 主播名字 主播名称 昵称滚动 滚动显示",
        "LIVE_DANMAKU_BUTTON_FIX" to "直播弹幕按钮 弹幕开关 弹幕按钮错位 退出全屏 位置偏移 间距",
        "LIVE_FULLSCREEN_BUTTON_SYNC" to "直播全屏按钮 隐藏全屏按钮 全屏键 常驻 自动隐藏 点击显隐 播放器控制栏",
        "LIVE_MEDIA_NOTIFICATION" to "直播媒体通知 媒体卡片 HyperOS 小米 澎湃 通知栏 后台播放 暂停 恢复",
        "LIVE_TABLET_DIRECT_FULLSCREEN" to "平板直播 直接全屏 跳过窗口全屏 自动收起弹幕区 铺满屏幕",
        "LIVE_TABLET_LEVELS" to "手机竖屏 平板直播 分屏 窗口全屏 平板亮度和音量手势 左侧亮度 右侧音量 滑动调节",
        "LIVE_SC_PANEL" to "SC面板 Super Chat SuperChat 醒目留言 付费留言 历史记录 过期回看",
        "LIVE_FULLSCREEN_PINCH" to "双指捏合 放大 缩小 调整画面大小 恢复屏幕 还原屏幕 画面复位",
        "LIVE_DISABLE_MORE_DRAWER" to "禁止左滑 关闭左滑 更多直播 更多界面 直播推荐 侧栏 抽屉",
        "FULLSCREEN_GESTURE_REVERSE" to "反向手势 全屏方向 上下滑",
        "LIVE_MEDAL" to "粉丝勋章 粉丝牌 粉丝灯牌 亮牌 点亮粉丝牌 一键点亮",
        "LIVE_MEDAL_COUNT" to "粉丝勋章 粉丝牌 点亮 点赞次数 点赞数量",
        "LIVE_MEDAL_AUTO_REFRESH" to "粉丝勋章 粉丝牌 点亮后刷新",
        "DANMAKU_AIRBORNE" to "空降 空降返航 时间戳 跳转进度 弹幕跳转 返回原进度",
        DanmakuFps.KEY to "视频 直播 弹幕刷新率 帧数 FPS",
        "ENABLED" to "弹幕去重 重复弹幕 合并弹幕",
        "MAX_DIST" to "模糊匹配 字符差异 相似弹幕",
        "MAX_COSINE" to "模糊匹配 相似弹幕 相似度",
        "TRIM_PINYIN" to "拼音 同音字 谐音",
        "WHITELIST" to "白名单 不合并 保留弹幕",
        "BLACKLIST" to "黑名单 屏蔽弹幕 过滤弹幕",
        "FORCELIST" to "替换弹幕 正则表达式",
        "ENLARGE" to "弹幕字号 弹幕字体 热门弹幕放大",
        "REPORT_STATS" to "弹幕 统计 数量 耗时 处理记录",
        "REPORT_DETAILS" to "弹幕 统计 合并明细 合并记录"
    )

    fun choices(key: String): List<String> = when (key) {
        DanmakuFps.KEY -> DanmakuFps.options.values.toList()
        LiveComponent.ITEMS -> LiveComponent.entries.map { it.label }
        TopBackground.KEY -> TopBackground.labels
        MinePageStyle.KEY -> MinePageStyle.labels
        "HOME_GLASS_DISPLAY" -> listOf("仅显示图标", "同时显示图标和文字")
        "HOME_GLASS_ICON_STYLE" -> listOf("B 站默认图标", "B 站当前图标（含装扮）", "HyperModifier 图标")
        "APP_THEME" -> listOf("跟随系统", "浅色", "深色")
        "APP_LANGUAGE" -> listOf("简体中文", "繁體中文", "English")
        "PLAYER_LONG_PRESS_SPEED_VALUE" -> PlayerSpeedPolicy.longPressChoices(null).map(PlayerSpeedPolicy::longPressLabel)
        "HOME_GLASS_COLOR_MODE" -> FloatingAccent.options.values.toList()
        "HOME_GLASS_ACTION" -> BottomBarPolicy.actionKeys().map { if (it == "none") "关闭独立按钮" else BottomBarPolicy.name(it) }
        "HOME_BOTTOM_ITEMS", "HOME_GLASS_ITEMS" -> BottomBarPolicy.editableKeys().map(BottomBarPolicy::name)
        "DANMU_MARK" -> listOf("前缀", "后缀", "关闭")
        "MARK_STYLE" -> listOf("[x3]", "[×3]", "[3]", "(3)", "₍₃₎")
        else -> emptyList()
    }

    // Internal fields are edited through their visible pickers.
    fun entries(): List<Entry> = SettingsPages.visibleFields.map { field ->
        val page = SettingsPages.pageFor(field)
        Entry(field, page, SettingsPages.path(page), choices(field.key), keywords[field.key].orEmpty().split(' ').filter(String::isNotEmpty))
    } + listOf(
        page("配置备份", "导出或导入全部设置", "导入 导出 恢复 备份配置"),
        page("关于", "版本、参考项目与开源许可", "版本号 开源许可证"),
        page("更新", "检查更新与忽略指定版本", "检查更新 update release"),
        page("导航栏适配说明", "支持的页面与底部安全距离", "底部安全区 小白条适配"),
        page("弹幕统计", "弹幕处理数量、耗时与最近合并明细", "弹幕统计 处理记录", "弹幕合并设置"),
        page("功能检测", "查看各功能的适配情况与执行记录", "检测 生效 兼容 挂载 触发 Hook"),
        page("运行诊断", "模块加载状态与运行日志", "诊断 日志 错误 排查")
    )

    private fun page(title: String, help: String, extra: String, destination: String = title) = Entry(
        Config.Field("PAGE_$title", title, false, 0, 0, help), destination, SettingsPages.path(destination),
        extra = extra.split(' '), navigation = true)

    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).trim()

    private val vocabulary = ("直播 直播间 视频 全屏 手势 滑动 上滑 下滑 上下滑 禁止 禁用 关闭 切房 切换 " +
        "导航 导航栏 沉浸 沉浸式 状态栏 系统 底部 底栏 悬浮 自动 隐藏 收起 恢复 " +
        "粉丝 粉丝牌 粉丝勋章 勋章 点亮 点赞 次数 数量 刷新 " +
        "弹幕 合并 屏蔽 白名单 黑名单 相似 相似度 拼音 字号 放大 " +
        "发布 加号 按钮 颜色 自定义 顺序 距离 触发 灵敏度 模糊 毛玻璃 背景 " +
        "深色 浅色 主题 夜间 模式 备份 配置 导入 导出 日志 诊断 动态 评论 正文 横屏 竖屏").split(' ').distinct()

    private val separators = Regex("[\\s，,。；;]+")
    private val compoundWords = vocabulary.groupBy(String::first).mapValues { (_, words) -> words.sortedByDescending(String::length) }

    private fun split(value: String) = normalize(value).split(separators).filter(String::isNotEmpty)

    private fun segments(value: String): List<String> {
        val next = IntArray(value.length + 1) { -1 }
        next[value.length] = value.length
        for (offset in value.indices.reversed()) {
            val word = compoundWords[value[offset]]?.firstOrNull {
                value.startsWith(it, offset) && next[offset + it.length] >= 0
            } ?: continue
            next[offset] = offset + word.length
        }
        if (next[0] < 0) return listOf(value)
        return buildList {
            var at = 0
            while (at < value.length) {
                add(value.substring(at, next[at]))
                at = next[at]
            }
        }
    }

    fun tokens(query: String): List<String> = split(query).flatMap(::segments).distinct()

    /** Each term must occur. Rank by the weakest match and then by the strongest match. */
    class Index(entries: List<Entry>, private val language: String) {
        private fun variants(values: List<String>): Set<String> = values.flatMap {
            listOf(normalize(it), normalize(SettingsText.text(it, language)))
        }.filter(String::isNotEmpty).toSet()

        private data class Document(val entry: Entry, val fields: List<Set<String>>) {
            fun match(term: String): Int = fields.indexOfFirst { field -> field.any { term in it } }
        }

        private data class Hit(val entry: Entry, val exactTitle: Boolean, val weakest: Int, val strongest: Int)

        private val documents = entries.map { entry ->
            Document(entry, listOf(
                variants(listOf(entry.field.label)),
                variants(entry.choices),
                variants(entry.extra),
                variants(listOf(entry.field.help)),
                variants(listOf(entry.category, entry.field.key))
            ))
        }

        fun find(query: String, limit: Int = 40): List<Entry> {
            val literalTerms = split(query)
            if (literalTerms.isEmpty() || limit <= 0) return emptyList()
            val compoundTerms = literalTerms.associateWith(::segments)
            val exact = literalTerms.joinToString(" ")
            return documents.mapNotNull { doc ->
                val matches = literalTerms.map { term ->
                    val literal = doc.match(term)
                    if (literal == 0) return@map literal
                    val parts = compoundTerms.getValue(term).map(doc::match)
                    val splitMatch = parts.maxOrNull()?.takeIf { parts.none { it < 0 } } ?: -1
                    if (literal == -1) splitMatch else if (splitMatch == -1) literal else minOf(splitMatch, literal)
                }
                if (matches.any { it < 0 }) null
                else Hit(doc.entry, exact in doc.fields.first(), matches.max(), matches.min())
            }.sortedWith(compareByDescending<Hit> { it.exactTitle }.thenBy { it.weakest }.thenBy { it.strongest })
                .take(limit).map(Hit::entry)
        }
    }

    fun find(query: String, entries: List<Entry> = entries(), limit: Int = 40, language: String = "zh-CN"): List<Entry> =
        Index(entries, language).find(query, limit)
}
