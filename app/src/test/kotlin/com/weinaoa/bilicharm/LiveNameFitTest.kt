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
        check(LiveNameFit.width(212, 159, 572, 11, both) == 349)
        check(LiveNameFit.width(212, 159, 465, 11, listOf(382)) == 242)
        check(LiveNameFit.width(212, 159, 382, 11, listOf(465)) == null)
        check(LiveNameFit.width(212, 159, 572, 11, emptyList()) == null)
        check(LiveNameFit.width(212, 159, 382, 11, listOf(375)) == null)
        check(LiveNameFit.width(212, 159, 100, 11, both) == null)
        check(LiveNameFit.width(212, 0, 572, 11, both) == null)
    }
}
