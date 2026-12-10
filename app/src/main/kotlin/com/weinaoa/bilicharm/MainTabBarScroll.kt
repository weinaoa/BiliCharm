/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * Directional progress for main pages without a collapsible home AppBar.
 */
class MainTabBarScroll {
    private var fraction: Float = 0F

    fun fraction(): Float {
        return fraction
    }

    fun scrolled(dy: Int, height: Int, atTop: Boolean): Float = advance(dy.toFloat(), height, atTop)

    internal fun advance(pixels: Float, height: Int, atTop: Boolean): Float {
        fraction = if (atTop || height <= 0) 0f else (fraction + pixels / height).coerceIn(0f, 1f)
        return fraction
    }

    fun reset() {
        fraction = 0F
    }

    companion object {
        @JvmStatic fun supports(page: String): Boolean {
            return ((((page.equals("关注") || page.equals("动态")) || page.equals("会员购")) || page.equals("我的")) || page.equals("我"))
        }
    }
}
