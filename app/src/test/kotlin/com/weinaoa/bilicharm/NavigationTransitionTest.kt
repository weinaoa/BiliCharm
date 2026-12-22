/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.WindowManager.LayoutParams

object NavigationTransitionTest {
    @JvmStatic fun main(args: Array<String>) {
        with(MessageNavigationInsets) {
            for (prefix in listOf("", "/compose")) {
                check(isMessageRoute("bilibili", "link", "$prefix/im_home"))
                check(isMessageRoute("bilibili", "link", "$prefix/im_sessions/1"))
                check(!isMessageRoute("bilibili", "link", "$prefix/im_home_extra"))
            }
            check(isMessageRoute("bilibili", "im", "/chat/personal/1"))
            check(!isMessageRoute("bilibili", "link", "/compose/opus"))
            check(!isMessageRoute("https", "im", "/chat/personal/1"))
            check(!isMessageRoute(null, null, null))
        }
        val full = LayoutParams.MATCH_PARENT
        val resize = LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        for (owner in listOf(UNITED_VIDEO, UNITED_PLAYLIST, STORY_ACTIVITY)) {
            val bottom = android.view.Gravity.BOTTOM
            check(videoEditorWindow(owner, full, full, bottom, resize))
            check(videoEditorWindow(owner, full, full, bottom or android.view.Gravity.CENTER_HORIZONTAL,
                LayoutParams.SOFT_INPUT_ADJUST_NOTHING or LayoutParams.SOFT_INPUT_STATE_VISIBLE))
            check(!videoEditorWindow(owner, full, full, bottom, LayoutParams.SOFT_INPUT_ADJUST_PAN))
            check(!videoEditorWindow(owner, full, full, android.view.Gravity.CENTER, resize))
            check(!videoEditorWindow(owner, 800, full, bottom, resize))
            check(!videoEditorWindow(owner, full, LayoutParams.WRAP_CONTENT, bottom, resize))
            check(!videoEditorWindow(COMPOSE_VERTEX, full, full, bottom, resize))
            check(videoDialogResizesForIme(owner, full, resize))
            check(videoDialogResizesForIme(owner, full, resize or LayoutParams.SOFT_INPUT_STATE_VISIBLE))
            check(!videoDialogResizesForIme(owner, LayoutParams.WRAP_CONTENT, resize))
            check(!videoDialogResizesForIme(owner, full, LayoutParams.SOFT_INPUT_ADJUST_PAN))
            check(!videoDialogResizesForIme(owner, full, LayoutParams.SOFT_INPUT_ADJUST_NOTHING))
        }
        check(!videoDialogResizesForIme(COMPOSE_VERTEX, full, resize))
        check(replyDialogResizesForIme(COMPOSE_VERTEX, full, resize or LayoutParams.SOFT_INPUT_STATE_VISIBLE))
        check(!replyDialogResizesForIme(COMPOSE_VERTEX, LayoutParams.WRAP_CONTENT, resize))
        check(!replyDialogResizesForIme(COMPOSE_VERTEX, full, LayoutParams.SOFT_INPUT_ADJUST_PAN))
        check(!replyDialogResizesForIme(UNITED_VIDEO, full, resize))

        val windows = List(2) { NavigationVisibility() }
        val outgoing = windows.first()
        for (started in listOf(true, false)) {
            outgoing.started = started
            check(outgoing.keepVideoExit(true, true, false, true))
            check(!outgoing.keepVideoExit(false, true, false, true))
            check(!outgoing.keepVideoExit(true, false, false, true))
            check(!outgoing.keepVideoExit(true, true, true, true))
            check(!outgoing.keepVideoExit(true, true, false, false))
        }
        val transitions = listOf(0 to true, 1 to true, 0 to false, 0 to true,
            1 to false, 0 to false, 0 to true, 0 to true)
        val expected = listOf(1, 3, 2, 3, 1, 0, 1, 1)
        fun visibleWindows(edge: Boolean, floating: Boolean) = windows.indices.sumOf { index: Int ->
            if (windows[index].needsNavigationInsets(edge, floating)) 1 shl index else 0
        }
        check(visibleWindows(true, true) == 0)
        transitions.forEachIndexed { frame, (index, show) ->
            windows[index].started = show
            check(visibleWindows(true, false) == expected[frame])
            check(visibleWindows(false, true) == expected[frame])
            check(visibleWindows(false, false) == 0)
        }
    }
}
