/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** A window may still draw after onPause, until it actually stops. */
internal class NavigationVisibility {
    var started = false

    fun needsNavigationInsets(edgeToEdge: Boolean, hasFloatingBar: Boolean): Boolean =
        started && (edgeToEdge || hasFloatingBar)
}
