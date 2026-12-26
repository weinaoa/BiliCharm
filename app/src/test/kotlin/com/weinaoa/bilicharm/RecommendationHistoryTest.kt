// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object RecommendationHistoryTest {
    @JvmStatic fun main(args: Array<String>) {
        val key = RecommendationHistory.KEY
        check(!Config().b(key))
        val previous = Config().with("HOME_GLASS_TOP_BAR", true)
        check(!previous.b(key))
        val enabled = previous.with(key, true)
        val saved = SettingsStore.decode(SettingsStore.encode(enabled), Config()).config()
        check(saved.b(key) && saved.b("HOME_GLASS_TOP_BAR"))
        check(SettingsSearch.find("找回").any { it.field.key == key && it.page == "视频播放" })
        for (n in listOf(-1, 0, 1, 8, 10, 99, 100, 101, 200, Int.MAX_VALUE)) {
            check(RecommendationHistory.limit(n, previous) == n)
            check(RecommendationHistory.limit(n, saved) == if (n > 0) Int.MAX_VALUE else n)
        }
        // Model the host's prepend + slice, including repeat cards and later pagination.
        val original = (1..150).toList()
        var feed = original
        repeat(30) { refresh ->
            val batch = listOf(5, 200 + refresh, 5, 300 + refresh)
            val before = feed
            feed = batch + before.take(RecommendationHistory.limit(10, saved))
            check(feed.take(batch.size) == batch && feed.drop(batch.size) == before)
        }
        check(feed.size == 270 && feed.takeLast(original.size) == original)
        val paged = feed + listOf(901, 902)
        check(paged.take(RecommendationHistory.limit(100, saved)) == paged)
        check(feed.take(RecommendationHistory.limit(10, previous)).size == 10)
    }
}
