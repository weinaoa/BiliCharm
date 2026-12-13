// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.io.File
import java.util.zip.ZipFile

internal object HostApk {
    // IntegrApplicationService extracts each embedded module under its own package.
    // An installed module can coexist with this copy, so package visibility is irrelevant.
    fun isEmbedded(module: File, cacheDir: File, packageName: String): Boolean =
        module.parentFile == File(cacheDir, "code_cache/mods/$packageName") &&
            module.extension == "apk" && module.nameWithoutExtension.toUIntOrNull() != null

    // NPatch may expose the wrapper as sourceDir after loading the original APK.
    // Follow OriginApkHelper's CRC-based cache key, never guess from other cached APKs.
    fun dexSource(apk: File, cacheDir: File): File? = ZipFile(apk).use { zip ->
        val original = zip.getEntry("assets/npatch/origin.apk")
        if (original == null || zip.getEntry("assets/npatch/config.json") == null) {
            return apk.takeIf { zip.getEntry("classes.dex") != null }
        }
        val cached = File(cacheDir, "code_cache/${original.crc}.apk")
        check(cached.isFile && cached.length() == original.size && ZipFile(cached).use {
            it.getEntry("AndroidManifest.xml") != null && it.getEntry("classes.dex") != null
        }) { "NPatch original APK missing or invalid" }
        cached
    }
}
