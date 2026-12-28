// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object SuperChatHistoryTest {
    private class User(val userName: String)
    class Medal(val medalName: String, val medalLevel: Int) {
        fun getMedalColorStart() = 0xff2266aa.toInt()
        fun getMedalColorEnd() = 0xff3277bb.toInt()
        fun getMedalColorText() = -1
    }
    private class Item(val id: Long, val message: String, private val anonymous: Boolean = false) {
        val price = 30
        val userInfo = User("观众")
        val startTime = 100L
        val endTime = 160L
        var faceUrl: String? = null
        var messageTrans: String? = null
        var medalInfo: Medal? = null
        var groupMedal: Medal? = null
        fun getFace() = faceUrl
        fun getAnchorGuardLevel() = if (faceUrl == null) 0 else 3
        fun isMystery() = anonymous
    }

    @JvmStatic fun main(args: Array<String>) {
        val key = FeatureProbe.LIVE_SC.key
        check(!Config().b(key))
        val old = SettingsStore.decode("""{"LIVE_MEDAL":true}""", Config()).config
        check(!old.b(key) && old.b("LIVE_MEDAL"))
        check(SettingsStore.decode(SettingsStore.encode(old.with(key, true)), Config()).config.b(key))
        for (query in listOf("SC面板", "醒目留言", "superchat")) {
            check(SettingsSearch.find(query).any { it.page == "直播" && it.field.key == key })
        }

        val reader = SuperChatReader(Item::class.java)
        check(reader.read(null) == null && reader.read("wrong") == null)
        check(reader.read(Item(1, " ")) == null)
        check(reader.read(Item(1, "留言", true))!!.sender.isEmpty())
        val item = checkNotNull(reader.read(Item(1, "留言")))
        check(item == SuperChat(1, "观众", "留言", 30, 100, 160))
        val face = "https://i2.hdslb.com/bfs/face/test.jpg"
        val visible = Item(2, "Hello").apply { faceUrl = face; messageTrans = "你好" }
        val card = checkNotNull(reader.read(visible))
        check(card.guard == 3 && card.face == face && card.translation == "你好")
        val badge = Medal("粉丝牌", 31)
        visible.medalInfo = badge
        check(reader.read(visible)?.medal == SuperChatMedal("粉丝牌", 31, 0xff2266aa.toInt(), 0xff3277bb.toInt(), -1))
        visible.medalInfo = Medal("", 0)
        check(reader.read(visible)?.medal == null)
        visible.medalInfo = null
        visible.groupMedal = badge
        check(reader.read(visible)?.medal?.level == 31)
        val hidden = checkNotNull(reader.read(Item(3, "匿名", true).apply { faceUrl = face; medalInfo = badge }))
        check(hidden.sender.isEmpty() && hidden.face == null && hidden.guard == 0 && hidden.medal == null)
        for (bad in listOf("file:///test", "https://i0.hdslb.com.example.org/a", "not a url")) {
            check(reader.read(visible.apply { faceUrl = bad })!!.face == null)
        }
        for ((index, threshold) in listOf(0, 50, 100, 500, 1000, 2000).withIndex()) {
            check(SuperChatTier.forPrice(threshold) == SuperChatTier.entries[index])
            val sc = item.copy(price = threshold)
            val live = sc.colorsAt(159)
            val expired = sc.colorsAt(160)
            check(sc.activeAt(159) && !sc.activeAt(160))
            check(expired == sc.colorsAt(161) && expired.body == live.header && expired.text != live.text)
            check(expired.header != live.header && expired.body != live.body)
            check(sc.copy(expires = 0).colorsAt(160) == live)
            if (index > 0) check(SuperChatTier.forPrice(threshold - 1) == SuperChatTier.entries[index - 1])
        }
        val h = SuperChatHistory()
        check(!h.receive(0, listOf(item)))
        check(h.receive(1, listOf(item, item)))
        check(!h.receive(1, listOf(item)))
        check(h.list(1) == listOf(item) && h.unread(1) == 1)
        h.read(1)
        check(h.receive(1, listOf(item.copy(message = "更新"))))
        check(h.unread(1) == 0)
        h.receive(2, listOf(item))
        check(h.remove(1, listOf(1L)) && !h.receive(1, listOf(item)))
        check(h.list(1).isEmpty() && h.list(2) == listOf(item))
        h.receive(2, (2L..205L).reversed().map { item.copy(id = it, sent = it + 100) })
        check(h.list(2).map { it.id } == (205L downTo 6L).toList() && h.unread(2) == 200)
        h.clear(2)
        check(h.list(2).isEmpty() && h.unread(2) == 0)
        check(!h.receive(2, listOf(item.copy(id = 205))))
        h.reset()
        for (i in 1L..9L) h.receive(i, listOf(item))
        check(h.list(1).isEmpty() && h.list(2).isNotEmpty())
        h.reset()
        check(h.list(9).isEmpty())
        println("Super Chat settings, decoding, expiry retention, replay, withdrawal, room isolation and limits passed")
    }
}
