/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.*
import java.util.regex.Pattern

internal object TopBackground {
    const val KEY = "HOME_TOP_BACKGROUND_REMOVAL"
    const val OFF = "off"
    const val ALL = "all"
    const val PARTIAL = "partial"
    val modes = listOf(OFF, ALL, PARTIAL)

    // The fade belongs to the channel row, independent of scroll position.
    fun erase(mode: String, rowFraction: Float): Int = when (mode) {
        ALL -> 255
        PARTIAL -> {
            val t = rowFraction.coerceIn(0f, 1f)
            (255 * t * t * (3 - 2 * t) + .5f).toInt()
        }
        else -> 0
    }
    val labels = listOf("关闭", "全部去除", "去除一部分")
}

/** Shared schema used by the engine, validation, persistence and settings UI. */
class Config {
    data class Field(val key: String, val section: String, val label: String, val value: Any?, val min: Int, val max: Int, val help: String) {
        fun key(): String = key

        fun section(): String = section

        fun label(): String = label

        fun value(): Any? = value

        fun min(): Int = min

        fun max(): Int = max

        fun help(): String = help
    }


    lateinit var values: MutableMap<String, Any?>

    constructor() {
        var m: MutableMap<String, Any?> = LinkedHashMap()
        for (f in FIELDS) {

            m.put(f.key(), f.value())
        }
        values = Collections.unmodifiableMap(m)
    }

    constructor(overrides: MutableMap<String, Any?>) {
        var m: MutableMap<String, Any?> = LinkedHashMap()
        for (f in FIELDS) {

            var v: Any? = (if (overrides.containsKey(f.key())) overrides.get(f.key()) else f.value())
            if ((f.value() is Boolean && !(v is Boolean))) {
                throw IllegalArgumentException((f.label() + "必须是布尔值"))
            }
            if (f.value() is Int) {
                if ((!(v is Number) || (((v as Number)).toDouble() != ((v as Number)).toInt().toDouble()))) {
                    throw IllegalArgumentException((f.label() + "必须是整数"))
                }
                var n: Int = ((v as Number)).toInt()
                if (((n < f.min()) || (n > f.max()))) {
                    throw IllegalArgumentException(((((f.label() + "范围 ") + f.min()) + "–") + f.max()))
                }
                v = n
            }
            if ((f.value() is String && ((!(v is String) || (((v as String)).length > 20000))))) {
                throw IllegalArgumentException((f.label() + "文本过长或格式错误"))
            }
            m.put(f.key(), v)
        }
        if (!Arrays.asList("prefix", "suffix", "off").contains(m.get("DANMU_MARK"))) {
            throw IllegalArgumentException("标记位置必须为 prefix / suffix / off")
        }
        if (!Arrays.asList("system", "light", "dark").contains(m.get("APP_THEME"))) {
            throw IllegalArgumentException("主题无效")
        }
        require(m["APP_LANGUAGE"] in listOf("zh-CN", "zh-TW", "en")) { "界面语言无效" }
        require((m["IGNORED_UPDATE"] as String).length <= 80) { "版本号过长" }
        require(m[TopBackground.KEY] in TopBackground.modes) { "顶栏背景模式无效" }
        require(m[MinePageStyle.KEY] in MinePageStyle.modes) { "我的页面样式无效" }
        if (!Arrays.asList("auto", "x", "multiply", "square", "round", "subscript").contains(m.get("MARK_STYLE"))) {
            throw IllegalArgumentException("标记样式无效")
        }
        if (("auto".equals(m.get("MARK_STYLE")) || ((!overrides.containsKey("MARK_STYLE") && overrides.containsKey("DANMU_SUBSCRIPT"))))) {
            m.put("MARK_STYLE", (if (false.equals(overrides.get("DANMU_SUBSCRIPT"))) "x" else "subscript"))
        }
        values = Collections.unmodifiableMap(m)
        BottomBarPolicy.validate(this)
        rules(s("FORCELIST"))
        patterns(s("WHITELIST"))
        patterns(s("BLACKLIST"))
        CommentFilterOptions.validate(this)
    }

    fun b(key: String): Boolean {
        return (values.get(key) as Boolean)
    }

    fun n(key: String): Int {
        return (values.get(key) as Int)
    }

    fun s(key: String): String {
        return (values.get(key) as String)
    }

    fun with(key: String, value: Any?): Config {
        var m: MutableMap<String, Any?> = LinkedHashMap(values)
        m.put(key, value)
        return Config(m)
    }

    data class Rule(val pattern: Pattern, val replacement: String) {
        fun pattern(): Pattern = pattern

        fun replacement(): String = replacement
    }

    companion object {
        @JvmField val FIELDS: MutableList<Field> = ArrayList()

        init {
            s("APP_THEME", "模块", "界面主题", "system", "仅改变模块界面的外观")
            s("APP_LANGUAGE", "模块", "界面语言", "zh-CN", "简体中文、繁體中文、English；保存并重启后生效")
            b("HIDE_LAUNCHER_ICON", "模块", "隐藏图标", "隐藏桌面入口，仍可从 B 站设置进入")
            s("IGNORED_UPDATE", "模块", "忽略更新", "", "只忽略选定版本，之后的新版本仍可检查")
            b("HOME_HIDE_BOTTOM_BAR", "首页", "滑动时收起底栏", "主界面与详情页上滑收起，下滑恢复")
            b("HOME_CUSTOM_BOTTOM_BAR", "首页", "自定义原生底栏", "调整入口与顺序，关闭后恢复原排列")
            s("HOME_BOTTOM_ITEMS", "首页", "原生入口与顺序", BottomBarPolicy.DEFAULT, "选择已有入口，至少保留两个页面")
            b("HOME_GLASS_CUSTOM_ITEMS", "首页", "自定义悬浮底栏入口", "单独配置悬浮入口与顺序")
            s("HOME_GLASS_ICON_STYLE", "首页", "悬浮底栏图标", "hypermodifier", "选择 B 站默认图标、B 站当前图标（含装扮）或 HyperModifier 图标；入口名称保持 B 站原文，发布按钮统一使用加号")
            s("HOME_GLASS_ITEMS", "首页", "悬浮入口与顺序", BottomBarPolicy.DEFAULT, "至少保留两个页面，独立按钮不重复显示")
            s("HOME_GLASS_ACTION", "首页", "右侧独立按钮", "publish", "将一个已有入口单独放在右侧")
            s("HOME_GLASS_ACTION_COLOR_MODE", "首页", "独立按钮背景颜色", "default", "默认使用 HyperModifier 的粉色背景，也可跟随装扮或自定义；需启用右侧独立按钮")
            s("HOME_GLASS_ACTION_COLOR", "首页", "自定义独立按钮背景颜色", "#FB7299", "用调色盘或 #RRGGBB 色号选择颜色，需选择自定义颜色并启用右侧独立按钮")
            s("HOME_GLASS_COLOR_MODE", "首页", "详情选中颜色", "pink", "用于动态详情的选中图文；主界面颜色遵循所选图标方案")
            s("HOME_GLASS_COLOR", "首页", "自定义选中颜色", "#FB7299", "用调色盘或 #RRGGBB 色号选择颜色")
            b("HOME_GLASS_TOP_BAR", "首页", "柔光玻璃顶栏", "为首页搜索栏和频道栏添加柔光玻璃背景，需 Android 13+")
            s(TopBackground.KEY, "首页", "去除顶栏背景", TopBackground.OFF, "可全部去除首页装扮背景，或保留上方并向下渐隐，需 Android 13+")
            b("HOME_GLASS_BOTTOM_BAR", "首页", "悬浮底栏", "主界面与详情页使用悬浮底栏，需 Android 13+")
            s(SoftGlassParameters.KEY, "首页", "柔光玻璃参数", "", "固定预览，调节模糊、折射、颜色与尺寸")
            b("HOME_FLOATING_GLASS_EFFECTS", "首页", "背景模糊与玻璃特效", "半透明模糊与折射，关闭后使用纯色")
            b("NAVIGATION_EDGE_TO_EDGE", "界面", "沉浸导航栏", "背景延伸至小白条后，按钮保留安全距离")
            b("IMMERSIVE_STATUS_BAR", "播放", "沉浸状态栏", "视频与直播延伸至顶部，控件自动避让")
            b("STATUS_BAR_PROTECTION", "播放", "状态栏渐变保护", "提高状态栏图标对比度，关闭后透明")
            b("PLAYER_TRIPLE_SPEED_MENU", "播放", "倍速菜单增加 3.0 倍", "在视频倍速菜单中加入 3.0 倍")
            b("PLAYER_LONG_PRESS_SPEED", "播放", "自定义长按倍速", "长按加速，松手恢复原倍速")
            b("PLAYER_LONG_PRESS_SPEED_LOCK", "播放", "长按上滑锁定倍速", "长按上滑锁定，再长按下滑恢复 1.0 倍；回滑撤销，退出视频清除")
            n("PLAYER_LONG_PRESS_SPEED_VALUE", "播放", "长按播放倍数", 300, 150, 500, "可跟随 B 站默认倍速，或选择 1.5～5.0 倍")
            b("PLAYER_SPEED_TIP", "播放", "长按提示显示具体倍数", "在长按提示中显示当前临时倍数")
            b("COMMENT_PRECISE_TIME", "评论", "评论区时间精确显示", "时间显示到秒；一小时内保留原格式，今天省日期、今年省年份")
            b(CommentFilter.ENABLED, "评论", "启用评论过滤", "过滤视频、动态和楼中楼评论，免过滤条件优先")
            FIELDS.addAll(CommentFilterOptions.fields)
            s(MinePageStyle.KEY, "我的", "修改我的页面样式", "original", "将“我的”页面服务入口改为按钮或列表；跟随原样式时保留客户端布局，保存并重启生效")
            b("ADVANCED_USER", "合并", "显示高级设置", "收起时仍使用已保存的高级参数")
            b("DANMAKU_AIRBORNE", "空降", "弹幕时间跳转（空降）", "点击带下划线的时间点，跳到对应进度")
            b("FULLSCREEN_GESTURE", "手势", "滑动切换全屏", "视频与横屏直播：上滑全屏，下滑退出；直播需禁止上下滑切房")
            b("FULLSCREEN_GESTURE_REVERSE", "手势", "反转全屏手势方向", "下滑进入全屏，上滑退出")
            b("LIVE_DISABLE_VERTICAL_SWIPE", "直播", "禁止上下滑切换直播间", "关闭滑动切房，保留弹幕列表滚动")
            b("LIVE_MEDIA_NOTIFICATION", "直播", "系统媒体通知", "直播后台播放使用系统媒体卡片，支持暂停和恢复")
            b(MediaIslandShare.SETTING, "播放", "超级岛拖拽分享", "在支持的小米系统上，从媒体岛拖出视频或直播间链接；直播需开启系统媒体通知")
            b("LIVE_DISABLE_MORE_DRAWER", "直播", "禁止左滑打开更多直播", "禁止左滑入口，仍可点击打开更多直播")
            b("LIVE_MEDAL", "直播", "显示点亮勋章入口", "竖屏直播间顶部显示点赞入口")
            n("LIVE_MEDAL_COUNT", "直播", "每次提交的点赞数", 50, 1, 3000, "点亮勋章时使用，默认 50 次")
            b("LIVE_MEDAL_AUTO_REFRESH", "直播", "点赞后刷新直播间", "点赞成功后重进直播间，更新勋章")
            b("ENABLED", "合并", "启用弹幕合并与处理", "合并重复弹幕，应用屏蔽、替换与显示规则")
            n("THRESHOLD", "合并", "合并时间窗口（秒）", 20, -1, 180, "与组内最早弹幕的最大时间差；0 仅合并同一时刻，-1 停止合并")
            b("FUZZY", "合并", "合并相似文本", "关闭后仅合并整理后相同的文本")
            n("MAX_DIST", "合并", "字符差异上限", 5, 0, 20, "字符出现次数的差异；越大越宽松，0 关闭此项及拼音匹配")
            n("MAX_COSINE", "合并", "相似度下限（%）", 45, 0, 1000, "越低越宽松；大于 100 关闭此项匹配")
            b("TRIM_PINYIN", "合并", "按拼音匹配", "忽略声调；需启用相似匹配且字符差异上限大于 0")
            b("TRIM_ENDING", "合并", "忽略末尾标点", "让“好看”和“好看！”可以匹配")
            b("TRIM_SPACE", "合并", "整理空格", "合并连续空格，去除中文字符间的空格")
            b("TRIM_WIDTH", "合并", "统一全角与半角", "减少字母、数字及部分标点的宽度差异")
            b("SAFE_FUZZY", "合并", "减少语义误合并", "跳过不足 6 字、数字或否定词不同的相似文本")
            n("CANDIDATE_LIMIT", "合并", "相似匹配检查上限", 512, 32, 4096, "每条最多检查的候选组数；降低可提速，也可能漏合并")
            b("CROSS_MODE", "例外", "合并不同位置弹幕", "允许滚动、顶部和底部弹幕互相合并")
            b("PROC_TYPE4", "例外", "处理底部固定弹幕", "关闭后保留这类弹幕原样")
            b("PROC_TYPE7", "例外", "处理高级弹幕", "只处理模式 7 的文本，保留坐标与动画")
            b("PROC_POOL1", "例外", "处理字幕池弹幕", "字幕可能依赖精确时序，默认关闭")
            s("FORCELIST", "例外", "文本替换规则", "", "每行“正则 => 替换文本”，箭头两侧留空格；支持 \$1、\$&、\$\$")
            b("FORCELIST_CONTINUE_ON_MATCH", "例外", "连续应用替换规则", "命中后继续处理；关闭时仅用首条命中规则")
            b("FORCELIST_APPLY_SINGULAR", "例外", "替换未合并弹幕", "关闭时单条弹幕显示原文，替换仍用于匹配")
            s("WHITELIST", "例外", "保留规则（白名单）", "", "每行一个正则，保留原文与样式；同时命中黑名单仍会屏蔽")
            s("BLACKLIST", "例外", "屏蔽规则（黑名单）", "", "每行一个正则；关键词可写 literal:关键词，忽略大小写")
            s("DANMU_MARK", "显示", "条数标记位置", "off", "在文字前、后显示，或关闭")
            s("MARK_STYLE", "显示", "条数标记样式", "round", "选择标记的显示形式")
            n("MARK_THRESHOLD", "显示", "条数标记门槛", 1, 1, 30000, "条数大于此值才显示；设为 2 时从 3 条开始")
            b("ENLARGE", "显示", "放大热门合并弹幕", "合并超过 5 条时放大，受字号上限限制")
            n("MAX_FONT", "显示", "放大字号上限", 50, 25, 200, "限制主动放大的字号，不缩小原有大字")
            b("MODE_ELEVATION", "显示", "优先保留固定位置", "混合位置合并时，依次优先底部、顶部、滚动")
            n("REPRESENTATIVE_PERCENT", "显示", "代表位置（%）", 0, 0, 100, "选取组内成员的时间与样式；0 最早，100 最晚")
            n("SHRINK_THRESHOLD", "显示", "缩小文字的密度门槛", 0, 0, 2000, "估算密度超过此值时缩小；越低越易触发，0 关闭")
            n("DROP_THRESHOLD", "显示", "减少弹幕的密度门槛", 0, 0, 2000, "估算密度超过此值时省略部分弹幕；0 关闭")
            n("SCROLL_THRESHOLD", "显示", "固定弹幕转滚动门槛", 0, 0, 5000, "估算宽度超过此值时转为滚动；非屏幕像素，0 关闭")
            b("TAKEOVER_AIJUDGE", "显示", "提高已处理弹幕权重", "权重至少设为 10，供 B 站智能屏蔽参考")
            b("REPORT_STATS", "弹幕统计", "记录处理统计", "记录数量与耗时，重复请求重复计数")
            b("REPORT_DETAILS", "弹幕统计", "保存最近合并明细", "需开启统计，保留最近响应的最多 20 组文本")
        }

        @JvmStatic private fun b(k: String, s: String, l: String, h: String) {
            FIELDS.add(Field(k, s, l, false, 0, 0, h))
        }

        @JvmStatic private fun n(k: String, s: String, l: String, d: Int, min: Int, max: Int, h: String) {
            FIELDS.add(Field(k, s, l, d, min, max, h))
        }

        @JvmStatic private fun s(k: String, sec: String, l: String, d: String, h: String) {
            FIELDS.add(Field(k, sec, l, d, 0, 0, h))
        }

        @JvmStatic fun simpleField(key: String): Boolean {
            return Arrays.asList("ENABLED", "THRESHOLD", "FUZZY", "DANMU_MARK", "MARK_STYLE", "APP_THEME", "ENLARGE", "FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE").contains(key)
        }

        @JvmStatic fun conservative(): Config {
            var m: MutableMap<String, Any?> = LinkedHashMap()
            m.put("THRESHOLD", 20)
            m.put("FUZZY", false)
            m.put("TRIM_PINYIN", true)
            m.put("TRIM_ENDING", true)
            m.put("TRIM_SPACE", true)
            m.put("TRIM_WIDTH", true)
            m.put("SAFE_FUZZY", true)
            m.put("CROSS_MODE", false)
            m.put("PROC_TYPE4", true)
            m.put("PROC_TYPE7", false)
            m.put("ENLARGE", false)
            m.put("MODE_ELEVATION", false)
            m.put("REPRESENTATIVE_PERCENT", 0)
            m.put("DANMU_MARK", "suffix")
            m.put("DANMU_SUBSCRIPT", false)
            m.put("SCROLL_THRESHOLD", 0)
            m.put("FORCELIST", "")
            m.put("FORCELIST_CONTINUE_ON_MATCH", true)
            return Config(m)
        }

        @JvmStatic fun rules(text: String): MutableList<Rule> {
            var out: MutableList<Rule> = ArrayList()
            for (line in java.util.regex.Pattern.compile("\\R").split(text)) {

                if (line.trim().isEmpty()) {
                    continue
                }
                var at: Int = line.indexOf(" => ")
                if ((at < 0)) {
                    throw IllegalArgumentException("替换规则格式：正则 => 替换文本（箭头两侧留空格）")
                }
                var repl: String = line.substring((at + 4))
                var p: Pattern = Pattern.compile(line.substring(0, at), (Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE))
                run {
                    var i: Int = 0
                    while ((i < (repl.length - 1))) {
                        if ((repl[i] == '$')) {
                            var c: Char = repl[++i]
                            if (Character.isDigit(c)) {
                                var j: Int = i
                                while (((j < repl.length) && Character.isDigit(repl[j]))) {
                                    j++
                                }
                                var group: Int = Integer.parseInt(repl.substring(i, j))
                                if ((group > p.matcher("").groupCount())) {
                                    throw IllegalArgumentException(("不存在捕获组 \$" + group))
                                }
                                i = (j - 1)
                            }
                        }
                        i++
                    }
                }
                out.add(Rule(p, repl))
                if ((out.size > 100)) {
                    throw IllegalArgumentException("最多 100 条替换规则")
                }
            }
            return out
        }

        @JvmStatic fun patterns(text: String): MutableList<Pattern> {
            var out: MutableList<Pattern> = ArrayList()
            for (line in java.util.regex.Pattern.compile("\\R").split(text)) {

                if (!line.trim().isEmpty()) {
                    out.add(Pattern.compile((if (line.startsWith("literal:")) Pattern.quote(line.substring(8)) else line), (Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)))
                    if ((out.size > 100)) {
                        throw IllegalArgumentException("最多 100 条规则")
                    }
                }
            }
            return out
        }
    }
}
