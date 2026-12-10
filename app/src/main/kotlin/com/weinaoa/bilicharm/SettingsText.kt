/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

/** Offline UI catalog. Call only for interface text, never rule inputs, logs or license documents. */
internal object SettingsText {
    private data class Entry(val source: String, val traditional: String, val english: String)
    private fun unescape(value: String) = buildString {
        var index = 0
        while (index < value.length) {
            val char = value[index++]
            if (char != '\\' || index >= value.length) append(char)
            else append(when (val next = value[index++]) { 'n' -> '\n'; 't' -> '\t'; else -> next })
        }
    }
    private val entries: List<Entry> by lazy {
        requireNotNull(SettingsText::class.java.classLoader!!.getResourceAsStream("settings-i18n.tsv")) {
            "UI language catalog missing"
        }.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotEmpty() && !it.startsWith('#') }.map { line ->
                val columns = line.split('\t')
                require(columns.size == 3)
                Entry(unescape(columns[0]), unescape(columns[1]), unescape(columns[2]))
            }.toList()
        }
    }
    private val exact by lazy { entries.associateBy { it.source } }
    private val prefixes by lazy { entries.sortedByDescending { it.source.length }.groupBy { it.source.first() } }
    private val autonyms = setOf("简体中文", "繁體中文", "English")
    fun option(value: String, language: String): String =
        if (language == "en" && value == "关闭") "Off" else text(value, language)
    fun text(source: String, language: String): String {
        if (language == "zh-CN" || source in autonyms || source.none { it in '\u4e00'..'\u9fff' }) return source
        fun Entry.translated() = if (language == "en") english else traditional
        exact[source]?.let { return it.translated() }
        // Composed labels contain fixed catalog fragments and runtime counts. Only known UI
        // fragments are substituted, in one pass; values are neither rewritten nor persisted.
        return buildString {
            var index = 0
            while (index < source.length) {
                val entry = prefixes[source[index]]?.firstOrNull { source.startsWith(it.source, index) }
                if (entry == null) append(source[index++])
                else { append(entry.translated()); index += entry.source.length }
            }
        }
    }
    fun sources(): Set<String> = exact.keys
}
