/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

internal data class SettingsPageBottomInsets(val root: Int, val scroll: Int) {
    companion object {
        fun resolve(edge: Boolean, navigation: Int, keyboard: Int): SettingsPageBottomInsets =
            if (edge && keyboard == 0) SettingsPageBottomInsets(0, navigation)
            else SettingsPageBottomInsets(maxOf(navigation, keyboard), 0)
    }
}
