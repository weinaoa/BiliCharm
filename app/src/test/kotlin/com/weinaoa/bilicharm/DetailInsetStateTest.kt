// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object DetailInsetStateTest {
    @JvmStatic
    fun main(args: Array<String>) {
        preserveWrapContentAcrossStop()
        followNativeResize()
        leaveScrollLayoutModeUntouched()
    }

    private fun preserveWrapContentAcrossStop() {
        val sheet = DetailInsetState()
        sheet.apply(6, -2, 138, 24, fixed = true)
        check(sheet.lastHeight == 162)
        sheet.restored()

        // Layout params can be restored before the window has remeasured the old frame.
        sheet.apply(6, -2, 162, 40, fixed = true)
        check(sheet.lastHeight == 178 && sheet.height == -2)
        sheet.restored()

        // A cached page can return with both of our previous values still in place.
        sheet.apply(46, 178, 178, 21, fixed = true)
        check(sheet.lastPadding == 27 && sheet.lastHeight == 159)
        check(sheet.padding == 6 && sheet.height == -2)
    }

    private fun followNativeResize() {
        val controls = DetailInsetState()
        controls.apply(3, 96, 96, 12, fixed = true)
        controls.apply(8, 112, 112, 16, fixed = true)
        check(controls.lastPadding == 24 && controls.lastHeight == 128)
        controls.restored()
        controls.apply(24, 128, 128, 0, fixed = true)
        check(controls.lastPadding == 8 && controls.lastHeight == 112)
    }

    private fun leaveScrollLayoutModeUntouched() {
        for (layoutMode in listOf(-1, -2, 600)) {
            val list = DetailInsetState()
            list.apply(17, layoutMode, 600, 39, fixed = false)
            check(list.lastHeight == layoutMode && list.lastPadding == 56)
            list.restored()
            list.apply(56, layoutMode, 600, 13, fixed = false)
            check(list.lastHeight == layoutMode && list.lastPadding == 30)
        }
    }
}
