// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod

/** One lazy set of APK readers for this process's hook installation. */
internal class HostDex(private val context: Context, private val moduleApk: String) : AutoCloseable {
    val loader: ClassLoader get() = context.classLoader
    @Suppress("DEPRECATION")
    private val info = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    val known895 = info.versionCode == 8950600
    private val process = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else
        runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrDefault(context.packageName)
    private val apks = context.applicationInfo.run { (listOf(sourceDir) + splitSourceDirs.orEmpty()).distinct().map(::File) }
    @Suppress("DEPRECATION")
    private val identity = DexIndex.identity(
        "$process:${info.versionCode}:${info.lastUpdateTime}:${BuildConfig.VERSION_CODE}:${Build.VERSION.SDK_INT}:${BuildConfig.HOOK_REVISION}",
        apks + File(moduleApk)
    )
    private val index = DexIndex(File(context.cacheDir, "bilicharm-dex-${process.hashCode()}"), identity)
    // An opt-in feature can be enabled after the snapshot was built without its queries.
    fun ready(config: Config) = index.restored && backToTopReady(config) && (process != context.packageName ||
        ((DanmakuFps.target(config) == null || index.contains("0:method:${DanmakuFpsHook.QUERY}")) &&
            (!config.b(RecommendationHistory.KEY) || index.contains("0:method:${RecommendationHook.QUERY}")) &&
            (!config.b("LIVE_SC_PANEL") || listOf(LiveSuperChatHook.ADD, LiveSuperChatHook.INIT, LiveSuperChatHook.DELETE)
                .all { index.contains("0:method:live SC $it") }) &&
            (!config.b("PLAYER_LONG_PRESS_SPEED_LOCK") || index.contains("0:method:story slide lock UI")) &&
            (!config.b("STORY_DISABLE_LONG_PRESS_MENU") || index.contains("0:method:story menu dispatch"))))
    private fun backToTopReady(config: Config) = Build.VERSION.SDK_INT < 33 || !config.b(BackToTop.KEY) ||
        BackToTop.lazyTypes.all { name ->
            index.contains("0:method:${BackToTop.query(name)}") ||
                runCatching { loader.loadClass("androidx.compose.foundation.lazy.$name") }.isFailure
        }

    private val native by lazy { loadDexKit(moduleApk) }
    private val readers = apks.mapIndexed { slot, apk ->
        DexReader(slot, index) {
            check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
                "Incomplete dex index; rebuilding on next launch"
            }
            HostApk.dexSource(apk, context.cacheDir)?.let { source ->
                native
                DexKitBridge.create(source.path)
            }
        }
    }

    fun each(action: (DexReader) -> Unit) = readers.forEach(action)

    fun method(label: String, query: FindMethod.() -> Unit): MethodRef =
        optionalMethod(label, query) ?: throw NoSuchMethodException("$label: no candidates")

    fun optionalMethod(label: String, query: FindMethod.() -> Unit): MethodRef? {
        val hits = mutableListOf<MethodRef>()
        each { hits += it.findMethod(label, query) }
        if (hits.size > 1) throw NoSuchMethodException("$label: ${hits.size} candidates")
        return hits.singleOrNull()?.also { FeatureAdapter.current()?.located?.incrementAndGet() }
    }

    fun rpc(request: String, response: String? = null, owner: Class<*>? = null): java.lang.reflect.Method {
        val match = method("RPC ${owner?.name} $request -> ${response ?: "handler"}") {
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
        try {
            index.save()
        } catch (error: Exception) {
            HookRuntime.log("DEX_CACHE_WRITE_FAILED: $error")
        } finally {
            index.clear()
        }
        DiagnosticLogs.record("DEX_INDEX", "restored=${index.restored} failed=${index.failed} hits=${index.hits} misses=${index.misses} slowest=${index.slowest}")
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
