/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.Collections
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

internal object DanmakuFps {
    const val KEY = "DANMAKU_FPS"
    const val DEFAULT = "default"
    val options = mapOf(DEFAULT to "默认", "30" to "30", "60" to "60")

    fun target(config: Config): Float? = when (config.s(KEY)) {
        "30" -> 30f
        "60" -> 60f
        else -> null
    }
}

/** Shared schema used by the engine, validation, persistence and settings UI. */
class Config {
    enum class Visibility { NORMAL, ADVANCED, INTERNAL }

    // Installed APK checks access key, value, min and max by their JVM names.
    data class Field(
        @get:JvmName("key") val key: String,
        val label: String,
        @get:JvmName("value") val value: Any,
        @get:JvmName("min") val min: Int,
        @get:JvmName("max") val max: Int,
        val help: String,
        val visibility: Visibility = Visibility.NORMAL
    ) {
        fun validate(input: Any?): Any {
            return when (value) {
                is Boolean -> {
                    require(input is Boolean) { "${label}必须是布尔值" }
                    input
                }
                is Int -> {
                    require(input is Number && input.toDouble() == input.toInt().toDouble()) { "${label}必须是整数" }
                    val number = input.toInt()
                    require(number in min..max) { "${label}范围 $min–$max" }
                    number
                }
                is String -> {
                    require(input is String && input.length <= 20000) { "${label}文本过长或格式错误" }
                    input
                }
                else -> error("未知配置类型 $key")
            }
        }
    }

    val values: Map<String, Any?>
    internal val liveComponents: Set<LiveComponent>

    constructor() {
        values = Collections.unmodifiableMap(FIELDS.associate { it.key to it.value })
        liveComponents = emptySet()
    }

    constructor(overrides: Map<String, Any?>) {
        val m = FIELDS.associateTo(linkedMapOf()) { field ->
            field.key to field.validate(if (field.key in overrides) overrides[field.key] else field.value)
        }
        require(m["DANMU_MARK"] in listOf("prefix", "suffix", "off")) { "标记位置必须为 prefix / suffix / off" }
        require(m["APP_THEME"] in listOf("system", "light", "dark")) { "主题无效" }
        require(m["APP_LANGUAGE"] in listOf("zh-CN", "zh-TW", "en")) { "界面语言无效" }
        require((m["IGNORED_UPDATE"] as String).length <= 80) { "版本号过长" }
        require(m[TopBackground.KEY] in TopBackground.modes) { "顶栏背景模式无效" }
        require(m[MinePageStyle.KEY] in MinePageStyle.modes) { "我的页面样式无效" }
        require(m[DanmakuFps.KEY] in DanmakuFps.options.keys) { "弹幕帧率无效" }
        require(m["MARK_STYLE"] in listOf("auto", "x", "multiply", "square", "round", "subscript")) { "标记样式无效" }
        if (m["MARK_STYLE"] == "auto" || ("MARK_STYLE" !in overrides && "DANMU_SUBSCRIPT" in overrides)) {
            m["MARK_STYLE"] = if (overrides["DANMU_SUBSCRIPT"] == false) "x" else "subscript"
        }
        values = Collections.unmodifiableMap(m)
        liveComponents = LiveComponent.parse(s(LiveComponent.ITEMS))
        BottomBarPolicy.validate(this)
        rules(s("FORCELIST"))
        patterns(s("WHITELIST"))
        patterns(s("BLACKLIST"))
        CommentFilterOptions.validate(this)
    }

    fun b(key: String) = values[key] as Boolean
    fun n(key: String) = values[key] as Int
    fun s(key: String) = values[key] as String

    fun with(key: String, value: Any?) = Config(values + (key to value))

    data class Rule(val pattern: Pattern, val replacement: String) {
        fun pattern(): Pattern = pattern

        fun replacement(): String = replacement
    }

    companion object {
        @JvmField val FIELDS = SettingsPages.fields

        @JvmStatic fun conservative() = Config(mapOf(
            "THRESHOLD" to 20,
            "FUZZY" to false,
            "TRIM_PINYIN" to true,
            "TRIM_ENDING" to true,
            "TRIM_SPACE" to true,
            "TRIM_WIDTH" to true,
            "SAFE_FUZZY" to true,
            "CROSS_MODE" to false,
            "PROC_TYPE4" to true,
            "PROC_TYPE7" to false,
            "ENLARGE" to false,
            "MODE_ELEVATION" to false,
            "REPRESENTATIVE_PERCENT" to 0,
            "DANMU_MARK" to "suffix",
            "DANMU_SUBSCRIPT" to false,
            "SCROLL_THRESHOLD" to 0,
            "FORCELIST" to "",
            "FORCELIST_CONTINUE_ON_MATCH" to true
        ))

        private const val FLAGS = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        private val lineBreak = Pattern.compile("\\R")

        @JvmStatic fun rules(text: String): MutableList<Rule> {
            val rules = mutableListOf<Rule>()
            for (line in lineBreak.split(text)) {
                if (line.isBlank()) continue
                val at = line.indexOf(" => ")
                require(at >= 0) { "替换规则格式：正则 => 替换文本（箭头两侧留空格）" }
                val pattern = Pattern.compile(line.substring(0, at), FLAGS)
                val replacement = line.substring(at + 4)
                var i = 0
                while (i < replacement.lastIndex) {
                    if (replacement[i++] != '$') continue
                    val start = i
                    if (!replacement[i++].isDigit()) continue
                    while (i < replacement.length && replacement[i].isDigit()) i++
                    val group = replacement.substring(start, i).toInt()
                    require(group <= pattern.matcher("").groupCount()) { "不存在捕获组 \$$group" }
                }
                rules.add(Rule(pattern, replacement))
                require(rules.size <= 100) { "最多 100 条替换规则" }
            }
            return rules
        }

        @JvmStatic fun patterns(text: String): MutableList<Pattern> {
            val patterns = mutableListOf<Pattern>()
            for (line in lineBreak.split(text)) {
                if (line.isBlank()) continue
                val regex = if (line.startsWith("literal:")) Pattern.quote(line.substring(8)) else line
                patterns.add(Pattern.compile(regex, FLAGS))
                require(patterns.size <= 100) { "最多 100 条规则" }
            }
            return patterns
        }
    }
}
