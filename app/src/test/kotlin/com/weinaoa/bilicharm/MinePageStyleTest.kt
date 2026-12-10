/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object MinePageStyleTest {
    class Item(@JvmField val title: String, @JvmField val uri: String)
    class Group(@JvmField var style: Int, @JvmField val title: String,
                @JvmField val itemList: List<Item>, @JvmField val button: Any)
    class Mine(@JvmField var sectionListV2: List<Group?>?, @JvmField val name: String = "fixture")
    class Response(@JvmField var data: Any?)
    class Unrelated(@JvmField val data: Any)
    class WrongGroup(@JvmField val style: String = "1")

    @JvmStatic fun main(args: Array<String>) {
        val key = MinePageStyle.KEY
        check(Config().s(key) == "original")
        check(Config(mutableMapOf("APP_THEME" to "dark")).s(key) == "original")
        for (mode in MinePageStyle.modes) {
            val saved = Config().with(key, mode)
            check(SettingsStore.decode(SettingsStore.encode(saved), Config()).config().s(key) == mode)
        }
        check(runCatching { Config().with(key, "invalid") }.exceptionOrNull() is IllegalArgumentException)
        val draft = SettingsDraft(Config())
        draft.edit(key, "list")
        check(draft.current().s(key) == "list" && draft.committed().s(key) == "original")
        draft.discard()
        check(!draft.dirty() && draft.current().s(key) == "original")
        for (query in listOf("修改我的页面样式", "我的 按钮", "我的 列表", "宫格")) {
            val entry = SettingsSearch.find(query).single { it.field.key == key }
            check(entry.page == "我的" && entry.category == "外观 › 我的")
        }
        val items = listOf(Item("设置", "bilibili://user_center/setting"))
        val button = Any()
        val first = Group(1, "推荐服务", items, button)
        val second = Group(7, "更多服务", items, button)
        val groups = listOf(first, null, second)
        val mine = Mine(groups)
        val adapter = MinePageStyleAdapter(Mine::class.java, Group::class.java, Response::class.java)
        check(adapter.apply(mine, "original") == 0 && first.style == 1 && second.style == 7)
        check(adapter.apply(Response(mine), "list") == 2 && first.style == 2 && second.style == 2)
        check(adapter.apply(mine, "list") == 0)
        check(adapter.apply(mine, "button") == 2 && first.style == 1 && second.style == 1)
        check(mine.sectionListV2 === groups && mine.name == "fixture")
        check(groups[0] === first && first.itemList === items && first.button === button && first.title == "推荐服务")
        check(items.single().uri == "bilibili://user_center/setting")
        check(adapter.apply(Unrelated(mine), "list") == 0 && first.style == 1)
        check(adapter.apply(Response(Any()), "list") == 0)
        check(adapter.apply(Response(null), "list") == 0 && adapter.apply(null, "list") == 0)
        check(adapter.apply(Mine(null), "list") == 0 && adapter.apply(Mine(emptyList()), "list") == 0)
        check(runCatching { MinePageStyleAdapter(Mine::class.java, WrongGroup::class.java, Response::class.java) }.isFailure)
        println("Mine page style checks passed: defaults, persistence, drafts, search, native metadata and response boundaries")
    }
}
