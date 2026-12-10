// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.util.Log

internal object CompatibilityDiagnostics {
    private const val MAX_ADAPTERS = 40
    private val latest = LinkedHashMap<String, String>(MAX_ADAPTERS, .75f, true)

    fun record(message: String) {
        val line = DiagnosticJournal.clean(message)
        synchronized(latest) {
            val adapter = line.takeWhile { !it.isWhitespace() }
            if (latest.put(adapter, line) == line) return
            if (latest.size > MAX_ADAPTERS) latest.keys.iterator().run { next(); remove() }
        }
        DiagnosticLogs.hook(line)
        Log.i("BiliCompat", line)
    }
}
