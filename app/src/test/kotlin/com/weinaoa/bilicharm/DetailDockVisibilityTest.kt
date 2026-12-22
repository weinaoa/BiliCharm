/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object DetailDockVisibilityTest {
    @JvmStatic fun main(args: Array<String>) {
        // A half-expanded Story sheet may be taller than its visible area.
        for (top in listOf(1038, 700, 220, 1038, 2100)) check(storyDockOffset(top, 2340, 240) == 0f)
        val drag = listOf(2100, 2150, 2250, 2340, 2420, 2250, 2100)
        check(drag.map { storyDockOffset(it, 2340, 240) } == listOf(0f, 50f, 150f, 240f, 240f, 150f, 0f))
        val scroll = DetailBarScroll()
        scroll.bind(Any())
        scroll.touch(100)
        scroll.scrolled(60, 120, false, 110)
        fun offsets() = drag.map { dockTranslation(storyDockOffset(it, 2340, 240), 240, 3f, scroll.fraction()) }
        check(offsets() == listOf(126f, 126f, 150f, 240f, 240f, 150f, 126f))
        scroll.scrolled(60, 120, false, 350)
        check(offsets().all { it == 252f })
        scroll.scrolled(-120, 120, true, 400)
        check(offsets().first() == 0f)
        scroll.bind(Any())
        check(scroll.scrolled(120, 120, false, 410) == 0f)
        check(storyInputOverflow(1247, 121, 1247) == 0)
        check(storyInputOverflow(1308, 121, 1247) == 61)
        check(storyInputOverflow(1368, 121, 1247) == 0)
        check(storyInputOverflow(60, 121, 0) == 0)
        val transition = CommentDockTransition()
        repeat(3) {
            check(transition.hold(0, false, true))
            check(transition.hold(80, false, true))
            check(!transition.hold(96, true, true) && !transition.waiting)
        }
        check(transition.hold(100, false, true))
        check(!transition.hold(400, false, true))
        check(!transition.hold(416, false, false) && !transition.waiting)
        val visibility = DetailDockVisibility()
        check(visibility.update(false, true))
        // Screenshot/notification windows must preserve the existing dock without an editor.
        check(visibility.update(false, false))
        check(!visibility.update(true, false))
        // Back first closes the keyboard, while the comment editor still owns focus.
        repeat(30) { check(!visibility.update(false, false)) }
        check(!visibility.update(true, false))
        check(!visibility.update(false, false))
        // Back closes the editor. Restore once, and preserve visibility on later focus loss.
        check(visibility.update(false, true))
        check(visibility.update(false, false))
        check(visibility.update(false, true))
        // Visible IME wins even if a focus callback arrives before the inset update.
        check(!visibility.update(true, true))
        check(visibility.update(false, true))
        check(!visibility.update(true, false))
        visibility.reset()
        check(visibility.update(false, false))
        println("Detail dock visibility: editor return, keyboard reopen, focus overlays and reset passed")
    }
}
