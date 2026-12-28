// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object LiveNameFitTest {
    @JvmStatic fun main(args: Array<String>) {
        check(LiveNameFit.matches("直播昵称...", "直播昵称测试"))
        check(LiveNameFit.matches("名字…", "名字很长"))
        check(!LiveNameFit.matches("主播", "主播甲"))
        check(!LiveNameFit.matches("主播...", "另一位主播"))
        check(!LiveNameFit.matches("...", "主播"))
        check(!LiveNameFit.matches("主播...", "主播..."))
        check(!LiveNameFit.matches("主播...", "主播\n甲"))

        // 1080 px portrait header. The two hit targets overlap by 11 px.
        val both = listOf(382, 465)
        val afterAvatar = LiveNameFit.boundary(572, 371, 94, 215)
        check(afterAvatar == 572)
        check(LiveNameFit.boundary(afterAvatar, 371, 382, 476) == 382)
        check(LiveNameFit.boundary(afterAvatar, 371, 364, 476) == 364)
        check(LiveNameFit.width(212, 159, 572, 11, both) == 349)
        check(LiveNameFit.width(212, 159, 465, 11, listOf(382)) == 242)
        check(LiveNameFit.width(212, 159, 382, 11, listOf(465)) == null)
        check(LiveNameFit.width(212, 159, 572, 11, emptyList()) == null)
        check(LiveNameFit.width(212, 159, 382, 11, listOf(375)) == null)
        check(LiveNameFit.width(212, 159, 100, 11, both) == null)
        check(LiveNameFit.width(212, 0, 572, 11, both) == null)
        check(LiveNameFit.width(212, 159, 572, 11, emptyList(), true) == 159)
        check(LiveNameFit.width(212, 159, 382, 11, listOf(465), true) == 159)
        check(LiveNameFit.width(212, 159, 572, 11, both, true) == 349)
        check(LiveNameFit.width(212, 159, 370, 11, both, true) == null)

        val loop = LiveNameFit.Loop(320f, 32f)
        check(loop.period == 416f && loop.offset(0) == 0f)
        check(loop.offset(1000) == 64f && loop.offset(6000) == 384f)
        check(loop.offset(6500) == 0f && loop.offset(6500L * 10000 + 500) == 32f)
    }
}
