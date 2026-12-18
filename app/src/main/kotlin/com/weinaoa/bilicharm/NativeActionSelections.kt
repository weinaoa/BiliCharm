/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.WeakHashMap

/** Native booleans belong to one Compose owner, never to the last opened page. */
internal data class NativeActionSelection(val liked: Boolean, val favorited: Boolean, val accent: Int? = null) {
    fun resolve(index: Int, count: Int, semantic: Boolean): Boolean = when {
        count !in 4..5 -> semantic
        index == count-1 -> liked
        count == 5 && index == 3 -> favorited
        else -> semantic
    }
}

internal class NativeActionSelectionStore {
    private val values = WeakHashMap<Any,NativeActionSelection>()
    @Synchronized fun put(owner: Any, value: NativeActionSelection) { values[owner]=value }
    @Synchronized fun get(owner: Any): NativeActionSelection? = values[owner]
}

/** A missing favorite during recomposition must not move Like under the user's finger. */
internal class ToolbarActionCount {
    private var missingSince: Long? = null

    fun accept(previous: Int, next: Int, now: Long): Boolean {
        if (previous == 5 && next == 4) {
            val since = missingSince ?: now.also { missingSince = it }
            if (now - since < 700L) return false
        }
        missingSince = null
        return next in 4..5
    }
}
