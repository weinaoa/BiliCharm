/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * Require a continuous resumed interval after the actual splash goes away.
 */
class HomeStartupGate {
    private var settleMillis: Long = 0L

    private var clearSince: Long = -1
    private var waitingSince = -1L
    private var displayed = false
    private var pendingPasses = 2

    // Some hosts inflate the tab row only on splash exit. At most one layout and
    // one glass measurement pass may precede the first complete home frame.
    fun allowFirstDraw(ready: Boolean): Boolean {
        if (ready) pendingPasses = 0
        if (pendingPasses == 0) return true
        pendingPasses--
        return false
    }

    // A newly inflated TabHost may have labels before it has a current page.
    // Retry on pre-draw, bounded by one normal refresh interval for unknown hosts.
    fun selectionReady(now: Long, resolved: Boolean): Boolean {
        if (displayed) return true
        if (!resolved) {
            if (waitingSince < 0) waitingSince = now
            if (now - waitingSince < 100L) return false
        }
        displayed = true
        return true
    }

    constructor(settleMillis: Long) {
        this.settleMillis = settleMillis
    }

    fun update(now: Long, splashVisible: Boolean, inactive: Boolean): Boolean {
        if ((splashVisible || inactive)) {
            clearSince = -1
            return false
        }
        if ((clearSince < 0)) {
            clearSince = now
        }
        return ((now - clearSince) >= settleMillis)
    }
}
