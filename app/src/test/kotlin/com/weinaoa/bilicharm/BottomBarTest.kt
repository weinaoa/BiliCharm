/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.*

open class BottomBarTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(c: Boolean, why: String) {
            checks++
            if (!c) {
                throw AssertionError(why)
            }
        }

        @JvmStatic fun reject(r: Runnable, why: String) {
            var rejected: Boolean = false
            try {
                r.run()
            } catch (e: IllegalArgumentException) {
                rejected = true
            }
            check(rejected, why)
        }

        @JvmStatic fun main(args: Array<String>) {
            var c: Config = Config()
            check((!c.b("HOME_CUSTOM_BOTTOM_BAR") && !c.b("HOME_GLASS_CUSTOM_ITEMS")), "both customization defaults off")
            check(BottomBarPolicy.key("我的").equals("mine"), "host label aliases")
            check(BottomBarPolicy.key("关注").equals("following"), "follow is not confused with dynamic")
            check(BottomBarPolicy.key("新增入口").startsWith("native:"), "unknown host entry retained")
            var edited: Config = c.with("HOME_BOTTOM_ITEMS", "mine,home").with("HOME_GLASS_ITEMS", "shop,following,home")
            check((BottomBarPolicy.visible(edited, false))!!.equals(mutableListOf("mine", "home")), "native order")
            check((BottomBarPolicy.visible(edited, true))!!.equals(mutableListOf("shop", "following", "home")), "glass independent order")
            for (action in BottomBarPolicy.KEYS) {
                check(edited.with("HOME_GLASS_ACTION", action).s("HOME_BOTTOM_ITEMS").equals("mine,home"), ("action preserves native config " + action))
            }
            check(c.with("HOME_GLASS_ACTION", "none").s("HOME_GLASS_ACTION").equals("none"), "detach disabled")
            reject(lambda@ { c.with("HOME_GLASS_ACTION", "settings") }, "reject unknown detached key")
            reject(lambda@ { c.with("HOME_GLASS_ITEMS", "home,publish") }, "avoid losing all navigation")
            reject(lambda@ { c.with("HOME_BOTTOM_ITEMS", "home,home") }, "duplicate entries")
            reject(lambda@ { c.with("HOME_GLASS_COLOR", "transparent") }, "color must be opaque RGB")
            reject(lambda@ { c.with("HOME_GLASS_COLOR", "#GG0011") }, "invalid color code")
            check(c.with("HOME_GLASS_COLOR", "#12aBef").s("HOME_GLASS_COLOR").equals("#12aBef"), "mixed case color")
            check(((BottomBarPolicy.rank(mutableListOf("mine", "home"), "mine") == 0) && (BottomBarPolicy.rank(mutableListOf("mine", "home"), "following") == Integer.MAX_VALUE)), "stable unknown order")
            val keys = listOf("home", "publish", null, "shop", "mine", "native:新入口")
            check(BottomBarPolicy.nativeOrder(keys, listOf("mine", "home")) == listOf(4, 0, 5), "native order retains unknown routing")
            check(BottomBarPolicy.nativeOrder(keys.dropLast(1), listOf("following", "dynamic", "publish")) == listOf(0, 1, 3, 4), "unavailable selection falls back to native order")
            val merged = BottomBarPolicy.mergeEdit("home,dynamic,mine,shop", setOf("home", "mine", "shop"), listOf("mine", "home"))
            check(merged == "mine,dynamic,home", "editing an older host preserves an unavailable entry")
            val previous = BottomBarPolicy.available
            try {
                BottomBarPolicy.available = mutableListOf()
                check((!BottomBarPolicy.editableKeys().contains("dynamic") && BottomBarPolicy.editableKeys().contains("following")), "8.95 fallback hides unavailable dynamic")
                BottomBarPolicy.available = mutableListOf("home", "following", "publish", "shop", "mine")
                check(!BottomBarPolicy.editorOrder(BottomBarPolicy.DEFAULT).contains("dynamic"), "old stored dynamic does not create an editor row")
                check((BottomBarPolicy.displayedCount(BottomBarPolicy.DEFAULT) == 5), "row count excludes unavailable entries")
                check((BottomBarPolicy.editorOrder("mine,home").get(0))!!.equals("mine"), "filtering retains custom order")
                check((BottomBarPolicy.editorOrder(BottomBarPolicy.DEFAULT).size == 5), "editor includes all current native entries")
                reject(lambda@ { c.with("HOME_BOTTOM_ITEMS", java.lang.String.join(",", BottomBarPolicy.editorOrder("home,dynamic").stream().filter(lambda@ { k -> mutableListOf("home", "dynamic").contains(k) }).collect(java.util.stream.Collectors.toList()))) }, "an absent item cannot satisfy two-page minimum")
                BottomBarPolicy.available = mutableListOf("home", "dynamic", "mine")
                check((BottomBarPolicy.editableKeys().contains("dynamic") && !BottomBarPolicy.editableKeys().contains("following")), "a genuinely provided dynamic page remains editable")
            } finally {
                BottomBarPolicy.available = previous
            }
            System.out.println((("Bottom bar: " + checks) + " checks passed"))
        }
    }
}
