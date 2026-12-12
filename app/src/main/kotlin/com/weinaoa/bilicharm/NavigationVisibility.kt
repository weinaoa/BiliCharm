/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** A window may still draw after onPause, until it actually stops. */
internal class NavigationVisibility {
    var started = false

    // A finishing video can still supply the last frame of the return animation after onStop.
    fun keepVideoExit(applied: Boolean, video: Boolean, dialog: Boolean, finishing: Boolean): Boolean =
        applied && video && !dialog && finishing

    fun needsNavigationInsets(edgeToEdge: Boolean, hasFloatingBar: Boolean): Boolean =
        started && (edgeToEdge || hasFloatingBar)
}
