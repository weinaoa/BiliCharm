/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object DetailDockVisibilityTest {
    @JvmStatic fun main(args: Array<String>) {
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
