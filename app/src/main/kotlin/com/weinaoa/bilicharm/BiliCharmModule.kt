package com.weinaoa.bilicharm

import android.app.Application
import android.content.Context
import android.os.Bundle
import java.lang.reflect.Method
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.*
import io.github.libxposed.api.XposedModule

class BiliCharmModule : XposedModule() {
    private val installed: AtomicBoolean = AtomicBoolean()
    private val errorLogged: AtomicBoolean = AtomicBoolean()

    private val logged: AtomicInteger = AtomicInteger()

    private val callbacks: MutableSet<Method> = HashSet()

    @Volatile private var options = Merger.Options(Config())
    private val detailScroll = DetailBottomBarHook { options.config }

    private val settingsError: AtomicBoolean = AtomicBoolean()

    @Volatile private var previousConfig: String = ""

    @Volatile private var mergeReady: Boolean = false
    @Volatile private var gestureReady: Boolean = false
    @Volatile private var settingsReady: Boolean = false

    @Volatile private var runtimeError: String = ""

    private val background: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor(lambda@ { r -> var t: Thread = Thread(r, "BiliCharm-settings")
        t.setDaemon(true)
        return@lambda t })

    private val reports: ArrayBlockingQueue<String> = ArrayBlockingQueue(16)

    override fun onPackageReady(p: io.github.libxposed.api.XposedModuleInterface.PackageReadyParam) {
        if (!"tv.danmaku.bili".equals(p.getPackageName())) {
            return
        }
        HookRuntime.initialize(this)
        log(((((("MODERN_API_READY " + getApiVersion()) + " ") + getFrameworkName()) + " ") + getFrameworkVersion()))
        android.util.Log.i("BiliCharm", ((((("MODERN_API_READY " + getApiVersion()) + " ") + getFrameworkName()) + " ") + getFrameworkVersion()))
        val onCreate = object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val started = (param.thisObject as? Application) ?: (param.args.firstOrNull() as? Application)
                started?.let(::initializeApplication)
            }
        }
        try {
            val entry = android.app.Instrumentation::class.java.getMethod("callApplicationOnCreate", Application::class.java)
            HookRuntime.hookMethod(entry, onCreate)
            val applicationClass = p.applicationInfo.className?.let(p.classLoader::loadClass) ?: Application::class.java
            val method = generateSequence(applicationClass) { it.superclass }
                .takeWhile(Application::class.java::isAssignableFrom)
                .mapNotNull { owner -> owner.declaredMethods.firstOrNull { it.name == "onCreate" && it.parameterCount == 0 } }
                .firstOrNull()
            if (method != null) HookRuntime.hookMethod(method, onCreate)
        } catch (e: ReflectiveOperationException) {
            log("APPLICATION_STARTUP_UNSUPPORTED: $e")
        }
    }

    private fun initializeApplication(application: Application) {
        val context = application.baseContext ?: return
        if (context.packageName != "tv.danmaku.bili" || !installed.compareAndSet(false, true)) return
        EmbeddedModule.initialize(context, moduleApplicationInfo)
        if (EmbeddedModule.active) log("NPATCH_EMBEDDED")
        val started = android.os.SystemClock.elapsedRealtime()
        HostSettings.onChanged(this@BiliCharmModule::applySettings)
        readSettings(context)
        DiagnosticLogs.attach(application) {
            val c = options.config
            listOf("IMMERSIVE_STATUS_BAR", "NAVIGATION_EDGE_TO_EDGE", "STATUS_BAR_PROTECTION", "HOME_HIDE_BOTTOM_BAR",
                "HOME_GLASS_TOP_BAR", "HOME_GLASS_BOTTOM_BAR", "VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR", "FULLSCREEN_GESTURE", "PLAYER_LONG_PRESS_SPEED", "PLAYER_LONG_PRESS_SPEED_LOCK", "STORY_DISABLE_LONG_PRESS_MENU", "PLAYER_SPEED_TIP")
                .joinToString(" ") { "$it=${c.b(it)}" }
        }
        try { PlaybackDiagnostics.install(application) }
        catch (error: Throwable) { DiagnosticLogs.record("DIAGNOSTICS_ERROR", error.javaClass.name) }
        background.scheduleWithFixedDelay(lambda@ { readSettings(context)
            reportRuntime(context)
            try {
                for (i in 0 until 16) {
                    val json = reports.poll() ?: break
                    HostStats.record(context, json)
                }
                if (options.config.b("REPORT_STATS") && !EmbeddedModule.active && HostSettings.isMainProcess()) {
                    HostStats.flush(context, options.config)
                }
            } catch (error: Exception) {
                DiagnosticLogs.error("STATS_SYNC", error)
            } }, 2, 2, TimeUnit.SECONDS)
        try {
            FeatureAdapter.SCROLL.install(observer = true) { detailScroll.install(application) }
        } catch (e: Throwable) {
            log(("DETAIL_BOTTOM_BAR_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }

        // The tablet handle uses host resources only. Observe direct room launches before indexing.
        FeatureAdapter.CHAT.install(observer = true) { application.registerActivityLifecycleCallbacks(LiveChatToggleHook { options.config }) }
        FeatureAdapter.DANMAKU_BUTTON.install(observer = true) {
            application.registerActivityLifecycleCallbacks(LiveDanmakuButtonHook { options.config })
        }
        FeatureAdapter.COMPONENTS.install(observer = true) {
            application.registerActivityLifecycleCallbacks(LiveComponentHook { options.config })
        }

        // The very first launch can itself be a settings intent.
        runCatching { BiliSettingsHook.installRoute(application) }
            .onFailure { log("SETTINGS_ROUTE_UNSUPPORTED: $it") }
        val dex = runCatching { HostDex(context, moduleApplicationInfo.sourceDir) }
            .onFailure {
                FeatureAdapter.startupFailure = "DexKit · ${it.javaClass.simpleName}"
                FeatureAdapter.finished = true
                log("DEX_INIT_UNAVAILABLE: $it")
            }.getOrNull() ?: return
        val cached = dex.ready(options.config)
        // Start observing the launcher before an index rebuild can miss its first frame.
        val earlyHome = if (!cached && android.os.Build.VERSION.SDK_INT >= 33 &&
            HostSettings.isMainProcess() && options.config.b("HOME_GLASS_BOTTOM_BAR")) {
            runCatching {
                val intent = application.packageManager.getLaunchIntentForPackage(application.packageName)
                val info = intent?.resolveActivityInfo(application.packageManager, 0) ?: return@runCatching null
                HomeGlassHook { options.config }.also { FeatureAdapter.HOME.install(observer = true) { it.install(application, info.targetActivity ?: info.name) } }
            }.onFailure { log("HOME_GLASS_EARLY_UNAVAILABLE: $it") }.getOrNull()
        } else null
        fun attach() {
            val begin = android.os.SystemClock.elapsedRealtime()
            try {
                dex.use { installApplication(application, context, it, earlyHome) }
            } catch (error: Throwable) {
                FeatureAdapter.startupFailure = "接入失败 · ${error.javaClass.simpleName}"
                log("HOOK_INSTALL_FAILED: $error")
            } finally {
                FeatureAdapter.finished = true
                val elapsed = android.os.SystemClock.elapsedRealtime() - begin
                DiagnosticLogs.record("HOOK_INSTALL", "cached=$cached elapsed=${elapsed}ms")
            }
        }
        // Track live activities while the worker resolves uncached hooks.
        if (cached) attach() else {
            StartupActivities.begin(application)
            kotlin.concurrent.thread(name = "BiliCharm-dex", isDaemon = true) {
                try { attach() } finally { StartupActivities.finish(application) }
            }
        }
        DiagnosticLogs.record("HOOK_STARTUP", "cached=$cached elapsed=${android.os.SystemClock.elapsedRealtime() - started}ms")
    }

    private fun installApplication(application: Application, context: Context, dex: HostDex, earlyHome: HomeGlassHook?) {
        // A room deep link can initialize its scale limits before the first full dex scan finishes.
        val earlyPinch = FeatureProbe.LIVE_PINCH.enabled(options.config)
        if (earlyPinch) installLivePinch(dex)
        // Capture the initial SC delivery early. Bind its UI only once the header hooks
        // have caught up with an already resumed room on an uncached launch.
        val scReady = HostSettings.isMainProcess() && FeatureProbe.LIVE_SC.enabled(options.config) &&
            runCatching {
                FeatureAdapter.LIVE_SC.install {
                    LiveSuperChatHook.install(dex) { options.config }
                }
            }.onFailure { log("LIVE_SC_UNSUPPORTED: ${it.javaClass.simpleName}") }.isSuccess
        try {
            FeatureAdapter.GUARD_STICKER.install { LiveGuardSticker.install(dex) { options.config } }
        } catch (error: Throwable) {
            log("LIVE_GUARD_STICKER_UNSUPPORTED: $error")
        }
        try {
            LivePromotionWidth.install(dex) { options.config }
        } catch (error: Throwable) {
            log("LIVE_PROMOTION_WIDTH_UNSUPPORTED: $error")
        }
        HostHome.resolve(dex)
        if (HostSettings.isMainProcess()) DanmakuFps.target(options.config)?.let { rate ->
            runCatching {
                FeatureAdapter.FPS.install { DanmakuFpsHook.install(dex, rate) }
            }.onFailure { log("DANMAKU_FPS_UNSUPPORTED: $it") }
        }
        if (HostSettings.isMainProcess() && options.config.b(RecommendationHistory.KEY)) {
            runCatching {
                FeatureAdapter.HISTORY.install { RecommendationHook.install(dex) { options.config } }
            }.onFailure { log("RECOMMENDATION_HISTORY_UNSUPPORTED: $it") }
        }
        try {
            FeatureAdapter.CUSTOM.install(observer = true) { CustomBottomBarHook { options.config }.install(application) }
        } catch (e: Throwable) {
            log("CUSTOM_BOTTOM_BAR_UNSUPPORTED: " + e.javaClass.simpleName)
        }
        try {
            BiliSettingsHook.install(dex)
            settingsReady = true
        } catch (e: Throwable) {
            log(("SETTINGS_ENTRY_UNSUPPORTED: " + e))
        }
        val compatibility = java.util.function.Supplier { options.config }
        val opusBottomDock = ComposeOpusHook(compatibility)
        fun installAdapter(name: String, attach: () -> Boolean) {
            val status = try {
                if (attach()) "READY" else "NOT_APPLICABLE"
            } catch (failure: Throwable) {
                "UNSUPPORTED: $failure"
            }
            log("${name}_$status")
        }

        if (android.os.Build.VERSION.SDK_INT >= 33 && options.config.b(BackToTop.KEY)) {
            installAdapter("BACK_TO_TOP") {
                FeatureAdapter.TOP.install(observer = true) { BackToTopHook(compatibility).install(application, dex) }
            }
        }
        installAdapter("VIDEO_NATIVE_INSETS") { TheseusWindowInsetsHook(compatibility).install(dex) }
        installAdapter("COMPOSE_COMMENTS") { ComposeCommentHook(compatibility).install(application, dex) }
        installAdapter("COMPOSE_OPUS") { opusBottomDock.install(application, dex) }
        if (android.os.Build.VERSION.SDK_INT >= 33 && Application.getProcessName() == "${context.packageName}:web") {
            installAdapter("COLUMN_FLOATING") { ColumnFloatingDockHook(compatibility).install(application, dex) }
        }
        installAdapter("COMPOSE_HOME") {
            ComposeHomeHook.install(dex) && ComposeHomeScroll(compatibility).install(application)
        }

        try {
            FeatureAdapter.STATUS.install(observer = true) { ImmersiveStatusBarHook(lambda@ { options.config }).install(application, dex) }
        } catch (e: Throwable) {
            log(("IMMERSIVE_STATUS_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        try {
            FeatureAdapter.SCROLL.install(observer = true) { HomeBottomBarHook(lambda@ { options.config }).install(application, dex) }
        } catch (e: Throwable) {
            log(("HOME_BOTTOM_BAR_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        val detailGlass = if (android.os.Build.VERSION.SDK_INT >= 33)
            DetailFloatingBarHook { options.config } else null
        try {
            FeatureAdapter.NAV.install(observer = true) { NavigationBarHook(compatibility, opusBottomDock::handlesNavigation, detailGlass, detailScroll).install(application, dex) }
        } catch (e: Throwable) {
            log(("NAVIGATION_EDGE_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        try {
            if ((android.os.Build.VERSION.SDK_INT >= 33)) {
                val home = earlyHome ?: HomeGlassHook { options.config }
                FeatureAdapter.HOME.install(observer = true) {
                    home.resolve(dex)
                    if (earlyHome == null) home.install(application)
                }
            }
        } catch (e: Throwable) {
            log(("HOME_GLASS_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        try {
            if ((android.os.Build.VERSION.SDK_INT >= 33)) {
                FeatureAdapter.DETAIL.install(observer = true) { detailGlass?.install(application, dex) }
            }
        } catch (e: Throwable) {
            log(("DETAIL_FLOATING_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        try {
            FeatureAdapter.MEDAL.install { LiveMedalHook.install(application, dex) }
        } catch (e: Throwable) {
            log(("LIVE_MEDAL_UNSUPPORTED: " + e.javaClass.getSimpleName()))
        }
        if (scReady) runCatching {
            FeatureAdapter.LIVE_SC.install(observer = true) { StartupActivities.attach(application, LiveSuperChatHook) }
        }.onFailure { log("LIVE_SC_ENTRY_UNSUPPORTED: ${it.javaClass.simpleName}") }
        try {
            FeatureAdapter.JOIN.install { LiveJoinMessages.install(dex) { options.config } }
        } catch (error: Throwable) {
            log("LIVE_JOIN_UNSUPPORTED: $error")
        }
        try {
            FeatureAdapter.LIKE.install { LiveLikePrompt.install(dex) { options.config } }
        } catch (error: Throwable) {
            log("LIVE_LIKE_UNSUPPORTED: $error")
        }
        try {
            FeatureAdapter.ISLAND.install { MediaIslandHook.installVideo(dex) { options.config.b(MediaIslandShare.SETTING) } }
        } catch (e: Throwable) {
            log("MEDIA_ISLAND_VIDEO_UNSUPPORTED: $e")
        }
        try {
            FeatureAdapter.MEDIA.install { LiveMediaNotificationHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("LIVE_MEDIA_UNSUPPORTED: $e")
        }
        try {
            FeatureAdapter.DRAWER.install { LiveMoreDrawerHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("LIVE_MORE_DRAWER_UNSUPPORTED: $e")
        }

        try {
            FeatureAdapter.SEEK.install { AirborneHook.install(dex, lambda@ { options.config }) }
        } catch (e: Throwable) {
            log("AIRBORNE_UNSUPPORTED: $e")
        }
        try {
            PlayerSpeedHook(java.util.function.Supplier { options.config }).install(dex)
        } catch (e: Throwable) {
            log("PLAYER_SPEED_UNSUPPORTED: $e")
        }
        try {
            FeatureAdapter.TIME.install { CommentTimeHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("COMMENT_TIME_UNSUPPORTED: ${e.javaClass.simpleName}")
        }
        try {
            FeatureAdapter.FILTER.install { CommentFilterHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("COMMENT_FILTER_UNSUPPORTED: ${e.javaClass.simpleName}")
        }
        try {
            FeatureAdapter.MINE.install { MinePageStyleHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("MINE_STYLE_UNSUPPORTED: ${e.javaClass.simpleName}")
        }
        try {
            FeatureAdapter.MERGE.install { install(dex) }
            mergeReady = true
        } catch (e: Throwable) {
            runtimeError = ("弹幕接口不兼容：" + e.javaClass.getSimpleName())
            log(("INCOMPATIBLE: " + e))
        }
        try {
            FeatureAdapter.VIDEO_GESTURE.install { FullscreenGestureHook(lambda@ { options.config }).install(dex) }
            gestureReady = true
        } catch (e: Throwable) {
            runtimeError += (" 手势接口不兼容：" + e.javaClass.getSimpleName())
            log(("GESTURE_UNSUPPORTED: " + e))
        }
        background.execute { reportRuntime(context) }
        runCatching { FeatureAdapter.DIRECT.install { LiveDirectFullscreenHook.install(dex) { options.config } } }
            .onFailure { log("LIVE_DIRECT_FULLSCREEN_UNSUPPORTED: $it") }
        runCatching { FeatureAdapter.LEVELS.install { LivePlayerLevelHook.install(dex) { options.config } } }
            .onFailure { log("LIVE_PLAYER_LEVEL_UNSUPPORTED: $it") }
        if (!earlyPinch) installLivePinch(dex)
        try {
            FeatureAdapter.LIVE_GESTURE.install { LiveFullscreenGestureHook(java.util.function.Supplier { options.config }).install(dex) }
        } catch (e: Throwable) {
            log("LIVE_GESTURE_UNSUPPORTED: $e")
        }
    }

    private fun installLivePinch(dex: HostDex) {
        runCatching { FeatureAdapter.LIVE_PINCH.install { LivePinchHook.install(dex) { options.config } } }
            .onFailure { log("LIVE_PINCH_UNSUPPORTED: $it") }
    }

    private fun reportRuntime(context: Context) {
        if (((android.os.Build.VERSION.SDK_INT >= 28) && !"tv.danmaku.bili".equals(Application.getProcessName()))) {
            return
        }
        fun readiness(ready: Boolean) = if (ready) "已加载" else "未就绪"
        statusSummary = buildString {
            append("框架： ${getFrameworkName()} · libxposed API ${getApiVersion()}")
            append("\n弹幕接口： ${readiness(mergeReady)} · 手势接口： ${readiness(gestureReady)}")
            if (runtimeError.isNotEmpty()) append("\n$runtimeError")
        }
        if (EmbeddedModule.active) return
        try {
            var status: Bundle = Bundle()
            status.putBoolean("mergeReady", mergeReady)
            status.putBoolean("gestureReady", gestureReady)
            status.putString("error", runtimeError)
            status.putString("version", BuildConfig.VERSION_NAME)
            status.putInt("pid", android.os.Process.myPid())
            status.putBoolean("settingsReady", settingsReady)
            status.putString("gestureTrace", FullscreenGestureHook.lastTrace)
            status.putLong("gestureSeen", FullscreenGestureHook.lastTraceTime)
            context.getContentResolver().call(SettingsProvider.URI, "runtime", null, status)
        } catch (ignored: Throwable) {

        }
    }

    private fun readSettings(context: Context) {
        try {
            applySettings(HostSettings.read(context))
            settingsError.set(false)
        } catch (e: Throwable) {
            if (settingsError.compareAndSet(false, true)) {
                log(("Settings unavailable; keeping previous/default config: " + e.javaClass.getSimpleName()))
            }
        }
    }

    @Synchronized private fun applySettings(config: Config) {
        var json: String = SettingsStore.encode(config)
        if (json.equals(previousConfig)) {
            return
        }
        val stopSC = options.config.b("LIVE_SC_PANEL") && !config.b("LIVE_SC_PANEL")
        options = Merger.Options(config)
        runningConfig = config
        previousConfig = json
        errorLogged.set(false)
        if (!config.b("REPORT_STATS")) {
            reports.clear()
        }
        AirborneHook.onConfigChanged(config)
        if (stopSC) LiveSuperChatHook.clear()
        log("CONFIG_UPDATED")
    }

    @Throws(Exception::class)
    private fun install(dex: HostDex) {
        val request = PREFIX + "DmSegMobileReq"
        val async = dex.rpc(request)
        val sync = dex.rpc(request, PREFIX + "DmSegMobileReply", async.declaringClass)
        val reply = sync.returnType
        val moss = sync.declaringClass
        require(async.declaringClass == moss)
        val cacheRequest = PREFIX + "DmSegCacheReq"
        val cacheAsync = runCatching { dex.rpc(cacheRequest, owner = moss) }
            .onFailure { log("DANMAKU_CACHE_ASYNC_UNAVAILABLE: $it") }.getOrNull()
        val cacheSync = runCatching { dex.rpc(cacheRequest, reply.name, moss) }
            .onFailure { log("DANMAKU_CACHE_SYNC_UNAVAILABLE: $it") }.getOrNull()
        reply.getMethod("getElemsList")
        reply.getMethod("toBuilder")
        var handles: MutableList<MethodHook.Unhook> = ArrayList()
        try {
            var asyncHook: MethodHook = object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if ((param.args[1] == null)) {
                        return
                    }
                    try {
                        hookCallback(param.args[1], reply)
                    } catch (e: Throwable) {
                        error(e)
                    }
                }
            }
            handles.add(HookRuntime.hookMethod(async, asyncHook))
            var syncHook: MethodHook = object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if ((!param.hasThrowable() && reply.isInstance(param.getResult()))) {
                        param.setResult(transform(param.getResult()))
                    }
                }
            }
            handles.add(HookRuntime.hookMethod(sync, syncHook))
            cacheSync?.let { handles.add(HookRuntime.hookMethod(it, syncHook)) }
            cacheAsync?.let { handles.add(HookRuntime.hookMethod(it, asyncHook)) }
        } catch (e: Throwable) {
            for (handle in handles) {

                handle.unhook()
            }
            throw IllegalStateException("Hook installation rolled back", e)
        }
        log(((("HOOK_READY DMMoss; enabled=" + options.enabled()) + "; fuzzy=") + options.fuzzy()))
    }

    @Throws(Exception::class)
    @Synchronized private fun hookCallback(handler: Any?, reply: Class<*>) {
        var onNext: Method = (handler)!!.javaClass.getMethod("onNext", Any::class.java)
        if (callbacks.contains(onNext)) {
            return
        }
        HookRuntime.hookMethod(onNext, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (reply.isInstance(param.args[0])) {
                    param.args[0] = transform(param.args[0])
                }
            }
        })
        callbacks.add(onNext)
        log(("CALLBACK_READY " + (handler)!!.javaClass.getName()))
    }

    private fun transform(reply: Any?): Any? {
        if (!options.enabled()) {
            try {
                return AirborneHook.decorate(reply, options.config)
            } catch (e: Exception) {
                return reply
            }
        }
        try {
            var snapshot: Merger.Options = options
            var report: ProtoAdapter.Report = ProtoAdapter.process(reply, snapshot)
            var result: Any? = report.reply()
            if (snapshot.config.b("REPORT_STATS")) {
                reports.offer(Diagnostics.json(report))
            }
            if ((logged.getAndIncrement() < 10)) {
                var count: Method = (reply)!!.javaClass.getMethod("getElemsCount")
                log(((("MERGE " + count.invoke(reply)) + " -> ") + count.invoke(result)))
            }
            val decorated = AirborneHook.decorate(result, snapshot.config)
            if (result !== reply) FeatureProbe.MERGE.applied()
            return decorated
        } catch (e: Throwable) {
            FeatureProbe.MERGE.failed("处理失败")
            error(e)
            return reply
        }
    }

    private fun error(e: Throwable) {
        if (errorLogged.compareAndSet(false, true)) {
            log(("BYPASS: " + e))
        }
    }

    companion object {
        @Volatile internal var runningConfig = Config()
            private set
        @Volatile @JvmField var statusSummary: String = "模块正在加载"

        private val PREFIX: String = "com.bapis.bilibili.community.service.dm.v1."

        @JvmStatic private fun log(message: String) {
            HookRuntime.log(("[BiliCharm] " + message))
        }
    }
}
