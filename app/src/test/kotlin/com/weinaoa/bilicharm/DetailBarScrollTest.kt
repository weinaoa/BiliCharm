/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



class DetailBarScrollTest {
    companion object {
        private var checks: Int = 0

        @JvmStatic private fun check(value: Boolean, message: String) {
            checks++
            if (!value) {
                throw AssertionError(message)
            }
        }

        @JvmStatic fun main(args: Array<String>) {
            val button = BackToTop(96)
            val feed = Any()
            val reply = Any()
            check(!button.moved(feed, 95.5f, false), "ignore small moves")
            check(!button.canReveal(feed), "header drag cannot bypass the initial threshold")
            check(button.moved(feed, .5f, false), "threshold includes fractional movement")
            check(button.canReveal(feed), "a drag consumed by the app bar can reveal the idle button")
            check(!button.canReveal(reply), "a different list cannot reuse this drag")
            check(button.moved(feed, -1f, false), "reversing at the threshold keeps the button available")
            check(!button.moved(feed, 0f, false), "no movement cannot reveal the button")
            check(button.moved(feed, -12f, false), "a downward finger drag reveals the idle button")
            check(button.moved(feed, 12f, false), "both directions show it after the threshold")
            check(!button.moved(reply, 1f, false), "new page is independent")
            check(!button.moved(reply, -1f, false), "near-top reversal cannot earn the threshold")
            check(button.moved(feed, -1f, false) { 350 }, "restored list supports a short downward first gesture")
            check(button.moved(feed, -10f, false) { error("do not measure each frame") }, "reuse active list")
            check(!button.moved(feed, -340f, true), "manual scroll back to top resets the threshold")
            check(!button.canReveal(feed), "top clears drag eligibility")
            check(!button.moved(feed, 5f, false), "small scroll after reaching the top stays hidden")
            check(!button.moved(reply, 55f, false) { 60 }, "reported depth already includes the latest movement")
            check(!button.moved(reply, -35f, false), "opposite movement subtracts before the threshold")
            check(!button.moved(reply, 70f, false), "short back-and-forth motions do not add up")
            check(button.moved(reply, 1f, false), "remaining distance reaches the threshold")
            button.reset()
            check(!button.canReveal(reply), "tapping return to top clears drag eligibility")
            check(!button.moved(reply, 101f, true), "at top overrides distance")
            check(!button.moved(reply, 1f, false), "return to top clears distance")
            check(BackToTop.position(20, 180, 50) == 100, "center on safe width")
            check(BackToTop.position(800, 50, 100) == 50, "upper limit clears system bar")
            val bookmark = ScrollReturn()
            var restored = 0
            bookmark.remember(feed) { restored++; true }
            check(bookmark.available(feed) && !bookmark.available(reply), "only the original list can return")
            check(!bookmark.consume(reply) && restored == 0, "switching lists discards the old action")
            check(!bookmark.available(feed), "no stale action after a page change")
            bookmark.remember(feed) { restored++; true }
            check(bookmark.consume(feed) && !bookmark.consume(feed) && restored == 1, "one return per top click")
            bookmark.remember(reply) { false }
            check(!bookmark.consume(reply) && !bookmark.available(reply), "changed adapter fails closed")
            bookmark.remember(feed) { restored++; true }
            bookmark.clear()
            check(!bookmark.consume(feed) && restored == 1, "timeout and detach invalidate the bookmark")
            bookmark.remember(feed, null)
            check(!bookmark.available(feed), "no down arrow without a supported snapshot")
            val fine = DetailBarScroll()
            fine.bind(Any())
            fine.touch(100)
            repeat(8) { fine.consume(.25f, 8, 120) { false } }
            check(fine.fraction() == .25f, "subpixel input accumulates")
            check(fine.consume(-.5f, 8, 140) { false } == .1875f, "fractional reversal")
            check(fine.consume(.25f, 8, 150) { true } == 0f, "fractional delta at list start")
            for (invalid in listOf(0f, Float.NaN, Float.POSITIVE_INFINITY)) {
                check(fine.consume(invalid, 8, 160) { error("unexpected list query") } == null, "ignore invalid delta")
            }
            check(fine.consume(.25f, 8, 1651) { error("expired list query") } == null, "expired touch")

            fine.touch(2000)
            fine.scrolled(8, 8, false, 2010)
            fine.pause()
            check(fine.scrolled(-8, 8, false, 2020) == 1f, "return preserves collapse and ignores stale fling")
            fine.touch(2030)
            check(fine.scrolled(-8, 8, false, 2040) == 0f, "fresh touch restores dock")

            var scroll: DetailBarScroll = DetailBarScroll()
            var opus: Any? = Any()
            var comments: Any? = Any()
            scroll.touch(100)
            check((scroll.scrolled(200, 100, false, 101) == 0F), "no toolbar/list is a no-op")
            scroll.bind(opus)
            check((scroll.scrolled(100, 100, false, 200) == 0F), "initial layout does not hide")
            scroll.touch(300)
            check((scroll.scrolled(25, 100, false, 320) == .25F), "Opus parent scroll collapses")
            check((scroll.scrolled(25, 100, false, 350) == .5F), "child-consumed portion adds to parent portion")
            check((scroll.scrolled(100, 100, false, 1000) == 1F), "fling finishes collapse")
            check((scroll.scrolled(-25, 100, false, 2300) == .75F), "ongoing fling extends observation window")
            check((scroll.scrolled(100, 100, false, 3901) == .75F), "late programmatic scroll is ignored")
            scroll.touch(4000)
            check((scroll.scrolled(-25, 100, false, 4020) == .5F), "reverse swipe restores immediately")
            scroll.bind(opus)
            check((scroll.fraction() == .5F), "same surface retains progress")
            scroll.bind(comments)
            check((scroll.fraction() == 0F), "new comment panel starts visible")
            check((scroll.scrolled(100, 100, false, 4050) == 0F), "restored position of new panel is ignored")
            scroll.touch(4100)
            check((scroll.scrolled(25, 100, false, 4150) == .25F), "new panel reacts after touch")
            check((scroll.scrolled(-1, 100, true, 4200) == 0F), "at list top the bar is fully visible")
            scroll.scrolled(100, 100, false, 4250)
            scroll.reset()
            check((scroll.fraction() == 0F), "keyboard/pause/disabled resets progress")
            check((scroll.scrolled(100, 100, false, 4300) == 0F), "reset also clears old touch authorization")
            scroll.touch(4400)
            check((scroll.scrolled(100, 0, false, 4420) == 0F), "unmeasured toolbar stays visible")
            scroll.bind(null)
            scroll.touch(4500)
            check((scroll.scrolled(100, 100, false, 4520) == 0F), "leaving supported page stays visible")
            var previous: List<String> = BottomBarPolicy.available
            try {
                BottomBarPolicy.available = mutableListOf()
                check((BottomBarPolicy.actionKeys().get(0))!!.equals("none"), "disable option always comes first")
                check(!BottomBarPolicy.actionKeys().contains("dynamic"), "8.95 fallback excludes unavailable dynamic")
                BottomBarPolicy.available = mutableListOf("home", "following", "mine")
                check(BottomBarPolicy.actionKeys().equals(mutableListOf("none", "search", "home", "following", "mine")), "search is available alongside actual host entries")
                check((!BottomBarPolicy.actionKeys().contains("publish") && !BottomBarPolicy.actionKeys().contains("shop")), "other absent entries also disappear")
                BottomBarPolicy.available = mutableListOf("home", "dynamic", "mine")
                check(BottomBarPolicy.actionKeys().contains("dynamic"), "host-provided dynamic remains supported")
                check(Config().with("HOME_GLASS_ACTION", "following").s("HOME_GLASS_ACTION").equals("following"), "existing stored values remain compatible")
            } finally {
                BottomBarPolicy.available = previous
            }
            System.out.println(("Detail scroll and actions tests passed: " + checks))
        }
    }
}
