// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** Extract log events from both tagged and untagged HookRuntime messages. */
internal data class DiagnosticEvent(val category: String, val message: String) {
    companion object {
        private val channels = setOf("VIDEO", "PLAYER", "GESTURE", "IMMERSIVE", "NAVIGATION")

        fun parse(line: String): DiagnosticEvent? {
            var text = line.trimStart()
            if (text.startsWith('[')) {
                val closing = text.indexOf(']')
                if (closing < 1) return null
                text = text.substring(closing + 1).trimStart()
            }
            val name = text.takeWhile { it != ':' && !it.isWhitespace() }
            if (name.isEmpty() || name.startsWith("CONFIG") || name.startsWith("SETTINGS_")) return null
            val split = name.indexOf('_')
            val diagnostic = split >= 0 && name.substring(0, split) in channels
            if (!diagnostic && !name.startsWith("MAIN_NAV_") &&
                !name.endsWith("_READY") && "UNSUPPORTED" !in name) return null
            return DiagnosticEvent(name, text.substring(name.length).removePrefix(":").trimStart())
        }
    }
}
