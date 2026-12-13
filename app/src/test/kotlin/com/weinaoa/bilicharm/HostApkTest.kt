// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.io.File
import java.nio.file.Files
import java.util.zip.*

object HostApkTest {
    private fun zip(file: File, vararg entries: Pair<String, ByteArray>) {
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, data) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(data)
                out.closeEntry()
            }
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val dir = Files.createTempDirectory("host-apk").toFile()
        try {
            val pkg = "com.weinaoa.bilicharm"
            val modules = File(dir, "code_cache/mods")
            check(HostApk.isEmbedded(File(modules, "$pkg/4294967295.apk"), dir, pkg))
            for (name in listOf("other/1.apk", "$pkg/base.apk", "$pkg/1.dex", "$pkg/4294967296.apk"))
                check(!HostApk.isEmbedded(File(modules, name), dir, pkg))
            val base = File(dir, "base.apk")
            check(!HostApk.isEmbedded(base, dir, pkg))
            val manifest = "AndroidManifest.xml" to byteArrayOf(1)
            val dex = "classes.dex" to byteArrayOf(2)
            zip(base, manifest)
            check(HostApk.dexSource(base, dir) == null)
            zip(base, manifest, dex)
            check(HostApk.dexSource(base, dir) == base)
            val bytes = base.readBytes()
            val wrapper = File(dir, "wrapper.apk")
            zip(wrapper, manifest, dex, "assets/npatch/config.json" to "{}".toByteArray(),
                "assets/npatch/origin.apk" to bytes)
            val crc = CRC32().apply { update(bytes) }.value
            val cache = File(dir, "code_cache").apply { mkdir() }
            File(cache, "other.apk").writeBytes(bytes)
            check(runCatching { HostApk.dexSource(wrapper, dir) }.isFailure)
            val original = File(cache, "$crc.apk")
            original.writeBytes(bytes.copyOf(10))
            check(runCatching { HostApk.dexSource(wrapper, dir) }.isFailure)
            original.writeBytes(bytes)
            check(HostApk.dexSource(wrapper, dir) == original)
        } finally {
            dir.deleteRecursively()
        }
    }
}
