// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.io.File
import java.io.IOException

internal class DiagnosticJournal(directory: File, private val limit: Int = 256 * 1024) {
    private val active = directory.resolve("current.log")
    private val archived = directory.resolve("previous.log")

    @Synchronized
    fun append(line: String) {
        val record = (clean(line) + '\n').encodeToByteArray()
        require(record.size <= limit)
        active.parentFile?.let { parent ->
            if (!parent.mkdirs() && !parent.isDirectory) throw IOException("Cannot create diagnostic directory")
        }
        if (active.length() > limit.toLong() - record.size) {
            remove(archived)
            if (!active.renameTo(archived)) throw IOException("Cannot rotate diagnostic log")
        }
        java.io.FileOutputStream(active, true).use { it.write(record) }
    }

    @Synchronized
    fun snapshot(): String = buildString {
        readInto(archived, this)
        readInto(active, this)
    }

    @Synchronized
    fun clear() {
        remove(active)
        remove(archived)
    }

    private fun readInto(file: File, output: StringBuilder) {
        if (!file.isFile) return
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4096)
            var count = reader.read(buffer)
            while (count >= 0) {
                output.appendRange(buffer, 0, count)
                count = reader.read(buffer)
            }
        }
    }

    private fun remove(file: File) {
        if (file.exists() && !file.delete()) throw IOException("Cannot remove ${file.name}")
    }

    companion object {
        private val breaks = Regex("[\\r\\n\\u2028\\u2029]+")
        private val links = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val credentials = Regex("(cookie|authorization|access[_-]?token|sessdata)\\s*[:=]\\s*(?:(?:bearer|basic)\\s+)?\\S+", RegexOption.IGNORE_CASE)

        fun clipboardExcerpt(snapshot: String): String {
            val start = snapshot.length - 48 * 1024
            if (start <= 0) return snapshot
            if (snapshot[start - 1] == '\n') return snapshot.substring(start)
            val endOfRecord = snapshot.indexOf('\n', start)
            if (endOfRecord in start until snapshot.lastIndex) return snapshot.substring(endOfRecord + 1)
            // A single oversized record may occupy the entire buffer.
            val splitPair = snapshot[start].isLowSurrogate() && snapshot[start - 1].isHighSurrogate()
            return snapshot.substring(if (splitPair) start + 1 else start)
        }

        fun clean(value: String): String {
            val singleLine = breaks.replace(value.take(700), " ")
            return credentials.replace(links.replace(singleLine, "[url]")) { match ->
                match.groupValues[1] + "=[redacted]"
            }
        }
    }
}
