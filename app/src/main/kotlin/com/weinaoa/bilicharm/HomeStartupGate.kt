/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * Require a continuous resumed interval after the actual splash goes away.
 */
class HomeStartupGate {
    private var settleMillis: Long = 0L

    private var clearSince: Long = -1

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
