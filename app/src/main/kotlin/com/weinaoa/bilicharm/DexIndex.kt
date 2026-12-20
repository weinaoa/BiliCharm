// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

/** One installation pass owns this index. Publish only complete, checksummed snapshots. */
internal class DexIndex(private val file: File, private val identity: String) {
    private val rows = linkedMapOf<String, List<String>>()
    val restored = runCatching { restore() }.getOrElse { rows.clear(); false }
    var failed = false
        private set
    var hits = 0
        private set
    var misses = 0
        private set
    var slowest = ""
        private set
    private var maxNs = 0L

    fun lookup(key: String, scan: () -> List<String>): List<String> {
        rows[key]?.let { hits++; return it }
        misses++
        val start = System.nanoTime()
        val values = try {
            scan()
        } catch (failure: Throwable) {
            failed = true
            throw failure
        }
        val ns = System.nanoTime() - start
        if (ns > maxNs) {
            maxNs = ns
            slowest = "${key.take(90)} ${ns / 1_000_000}ms"
        }
        rows[key] = values
        return values
    }

    private fun restore(): Boolean {
        if (file.length() !in 9L..LIMIT) return false
        val bytes = file.readBytes()
        val input = DataInputStream(bytes.inputStream())
        if (input.readLong() != CRC32().apply { update(bytes, 8, bytes.size - 8) }.value) return false
        if (input.readUTF() != identity) return false
        repeat(input.count()) {
            val key = input.readUTF()
            require(rows.put(key, List(input.count()) { input.readUTF() }) == null)
        }
        require(input.available() == 0)
        return rows.isNotEmpty()
    }

    private fun DataInputStream.count() = readInt().also { require(it in 0..65536) }

    fun save() {
        if (failed) {
            file.delete()
            return
        }
        if (misses == 0 || rows.isEmpty()) return
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeUTF(identity)
            out.writeInt(rows.size)
            rows.forEach { (key, values) ->
                out.writeUTF(key)
                out.writeInt(values.size)
                values.forEach(out::writeUTF)
            }
        }
        val bytes = buffer.toByteArray()
        require(bytes.size + 8 <= LIMIT)
        val temp = File.createTempFile("dex-index", ".tmp", file.parentFile)
        try {
            DataOutputStream(temp.outputStream().buffered()).use {
                it.writeLong(CRC32().apply { update(bytes) }.value)
                it.write(bytes)
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    fun contains(key: String) = key in rows

    fun clear() = rows.clear()

    companion object {
        private const val LIMIT = 8L * 1024 * 1024

        fun identity(version: String, apks: List<File>): String = buildString {
            appendLine("1:$version")
            for (apk in apks) appendLine("${apk.path}:${apk.length()}:${apk.lastModified()}")
        }
    }
}
