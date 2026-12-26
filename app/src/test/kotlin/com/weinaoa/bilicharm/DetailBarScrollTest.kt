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
            check(button.moved(feed, .5f, false), "threshold includes fractional movement")
            check(!button.moved(feed, -1f, false), "reversing hides immediately")
            check(button.moved(feed, 12f, false), "resuming down shows again")
            check(!button.moved(reply, 1f, false), "new page is independent")
            check(!button.moved(reply, 101f, true), "at top overrides distance")
            check(!button.moved(reply, 1f, false), "return to top clears distance")
            check(BackToTop.position(20, 180, 50) == 100, "center on safe width")
            check(BackToTop.position(800, 50, 100) == 50, "upper limit clears system bar")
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
