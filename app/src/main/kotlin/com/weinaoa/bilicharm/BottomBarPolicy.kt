/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Stable keys for the persisted native and floating navigation choices. */
object BottomBarPolicy {
    private val names = linkedMapOf(
        "home" to "首页",
        "dynamic" to "动态",
        "following" to "关注",
        "shop" to "会员购",
        "publish" to "发布",
        "mine" to "我"
    )
    val KEYS = names.keys.toList()
    val DEFAULT = KEYS.joinToString(",")
    @Volatile var available: List<String> = emptyList()

    private val labels = names.entries.associate { (key, label) -> label to key } +
        mapOf("我的" to "mine", "商城" to "shop", "投稿" to "publish")

    fun name(key: String): String = if (key == "search") "搜索" else names[key] ?: key
    fun key(label: String): String = labels[label] ?: "native:$label"

    fun parse(text: String): List<String> {
        val ordered = text.split(',').dropLastWhile(String::isEmpty)
        require(ordered.all(names::containsKey) && ordered.toSet().size == ordered.size) { "底栏项目无效或重复" }
        require(ordered.count { it != "publish" } >= 2) { "至少保留两个页面入口" }
        return ordered
    }

    fun validate(config: Config) {
        parse(config.s("HOME_BOTTOM_ITEMS"))
        parse(config.s("HOME_GLASS_ITEMS"))
        require(config.s("HOME_GLASS_ICON_STYLE") in setOf("bilibili_default", "bilibili", "hypermodifier")) { "悬浮图标样式无效" }
        require(config.s("HOME_GLASS_DISPLAY") in setOf("icons", "both")) { "底栏显示模式无效" }
        require(config.s("HOME_GLASS_ACTION") in setOf("none", "search") || config.s("HOME_GLASS_ACTION") in names) { "独立按钮无效" }
        require(config.s("HOME_GLASS_COLOR_MODE") in setOf("theme", "pink", "custom")) { "图标颜色模式无效" }
        require(rgb.matches(config.s("HOME_GLASS_COLOR"))) { "颜色格式为 #RRGGBB" }
        require(config.s("HOME_GLASS_ACTION_COLOR_MODE") in FloatingActionStyle.modes) { "独立按钮背景颜色模式无效" }
        require(rgb.matches(config.s("HOME_GLASS_ACTION_COLOR"))) { "独立按钮背景颜色格式为 #RRGGBB" }
    }

    fun showLabels(config: Config) = config.s("HOME_GLASS_DISPLAY") != "icons"

    fun visible(config: Config, glass: Boolean): List<String> =
        parse(config.s(if (glass) "HOME_GLASS_ITEMS" else "HOME_BOTTOM_ITEMS"))

    fun editableKeys(): List<String> {
        val hostKeys = available
        return if (hostKeys.isEmpty()) KEYS - "dynamic" else KEYS.filter(hostKeys::contains)
    }

    fun actionKeys(): List<String> = listOf("none", "search") + editableKeys()

    fun editorOrder(value: String): List<String> {
        val offered = editableKeys()
        return (parse(value).filter(offered::contains) + offered).distinct()
    }

    /** Update the edited entries without losing choices from a host version with more tabs. */
    fun mergeEdit(previous: String, offered: Set<String>, selected: List<String>): String {
        val replacement = selected.iterator()
        val result = buildList {
            for (key in parse(previous)) {
                if (key !in offered) add(key)
                else if (replacement.hasNext()) add(replacement.next())
            }
            while (replacement.hasNext()) add(replacement.next())
        }
        return result.joinToString(",")
    }

    fun displayedCount(value: String): Int {
        val offered = editableKeys()
        return parse(value).count(offered::contains)
    }

    fun rank(order: List<String>, key: String): Int = order.indexOf(key).takeUnless { it < 0 } ?: Int.MAX_VALUE

    /** Host indices in visual order, preserving unrecognized entries and a usable fallback. */
    fun nativeOrder(observed: List<String?>, order: List<String>): List<Int> {
        val native = observed.indices.filter { observed[it] != null }
        val selected = native.filter { observed[it] !in names || observed[it] in order }
        if (selected.none { observed[it] != "publish" }) return native
        return selected.sortedBy { rank(order, checkNotNull(observed[it])) }
    }

    private val rgb = Regex("#[0-9a-fA-F]{6}")
}
