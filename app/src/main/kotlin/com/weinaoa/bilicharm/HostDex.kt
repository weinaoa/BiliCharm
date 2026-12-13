// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.result.MethodData

/** One lazy set of APK readers for this process's hook installation. */
internal class HostDex(private val context: Context, private val moduleApk: String) : AutoCloseable {
    val loader: ClassLoader get() = context.classLoader
    @Suppress("DEPRECATION")
    val known895 = context.packageManager.getPackageInfo(context.packageName, 0).versionCode == 8950600
    private val readers = mutableListOf<DexKitBridge>()

    fun each(action: (DexKitBridge) -> Unit) {
        if (readers.isEmpty()) {
            loadDexKit(moduleApk)
            val app = context.applicationInfo
            try {
                for (apk in (listOf(app.sourceDir) + app.splitSourceDirs.orEmpty()).distinct()) {
                    val source = HostApk.dexSource(File(apk), context.cacheDir) ?: continue
                    if (source.path != apk) HookRuntime.log("NPATCH_ORIGINAL_DEX")
                    readers += DexKitBridge.create(source.path)
                }
            } catch (failure: Throwable) {
                close()
                throw failure
            }
        }
        readers.forEach(action)
    }

    fun method(label: String, query: FindMethod.() -> Unit): MethodData =
        optionalMethod(label, query) ?: throw NoSuchMethodException("$label: no candidates")

    fun optionalMethod(label: String, query: FindMethod.() -> Unit): MethodData? {
        val hits = mutableListOf<MethodData>()
        each { hits += it.findMethod(query) }
        if (hits.size > 1) throw NoSuchMethodException("$label: ${hits.size} candidates")
        return hits.singleOrNull()
    }

    fun rpc(request: String, response: String? = null, owner: Class<*>? = null): java.lang.reflect.Method {
        val match = method("RPC $request -> ${response ?: "handler"}") {
            searchPackages(request.substringBeforeLast('.'))
            matcher {
                owner?.let { declaredClass(it) }
                if (response == null) paramTypes(request, "com.bilibili.lib.moss.api.MossResponseHandler")
                else paramTypes(request)
                returnType(response ?: "void")
            }
        }
        check(match.usingFields.any { it.field.typeName == "com.bilibili.lib.moss.api.MossService" }) {
            "Missing MossService dispatch in ${match.descriptor}"
        }
        return match.getMethodInstance(loader)
    }

    override fun close() {
        readers.forEach { it.close() }
        readers.clear()
    }

    private fun loadDexKit(moduleApk: String) {
        try {
            System.loadLibrary("dexkit")
        } catch (unavailable: UnsatisfiedLinkError) {
            // LSPosed can give the module class loader a different native search path.
            val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
            val entry = ZipFile(moduleApk).use { zip ->
                abis.map { "lib/$it/libdexkit.so" }.firstOrNull { zip.getEntry(it) != null }
            } ?: throw unavailable
            System.load("$moduleApk!/$entry")
        }
    }
}
