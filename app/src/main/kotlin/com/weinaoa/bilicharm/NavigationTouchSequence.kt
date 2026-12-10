// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal class NavigationTouchSequence {
    var consuming = false
        private set

    fun onEvent(action: Int, x: Float, y: Float, width: Int, height: Int,
                inset: Int, visible: Boolean): Boolean = when (action) {
        DOWN -> {
            val fromBottom = height - y
            val reserved = MainBottomGeometry.consume(inset, height)
            val inside = x >= 0f && x < width && y >= 0f && fromBottom > 0f && fromBottom <= reserved
            (visible && inside).also { consuming = it }
        }
        UP, CANCEL -> consuming.also { consuming = false }
        else -> consuming
    }

    private companion object {
        const val DOWN = 0
        const val UP = 1
        const val CANCEL = 3
    }
}
