// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.util.concurrent.atomic.AtomicInteger

/** One set of installation evidence per adapter. Shared adapters do not share execution results. */
internal enum class FeatureAdapter {
    HOME, HISTORY, DETAIL, SCROLL, TOP, CUSTOM, MINE, STATUS, NAV, MEDIA, ISLAND,
    MENU, SPEED, LOCK, STORY, STORY_MENU, TIP, VIDEO_GESTURE, LIVE_GESTURE, LIVE_PINCH, LIVE_SC,
    DRAWER, DIRECT, LEVELS, CHAT, DANMAKU_BUTTON, COMPONENTS, GUARD_STICKER, JOIN, LIKE, MEDAL, MERGE, SEEK, FPS, TIME, FILTER;

    val located = AtomicInteger()
    val attached = AtomicInteger()
    val callbacks = AtomicInteger()
    @Volatile var observing = false
    @Volatile var problem: String? = null

    fun failure(stage: String, cause: Throwable) {
        // Exception messages can contain host data. Only expose stage and type.
        problem = "$stage · ${cause.javaClass.simpleName}"
    }

    fun <T> install(observer: Boolean = false, block: () -> T): T {
        val previous = installing.get()
        val lastProblem = problem
        installing.set(this)
        try {
            val result = block()
            if (observer) observing = true
            return result
        } catch (error: Throwable) {
            if (lastProblem === problem) {
                val lookup = error is NoSuchMethodException || error is ClassNotFoundException
                failure(if (lookup) "定位失败" else "接入失败", error)
            }
            throw error
        } finally {
            if (previous == null) installing.remove() else installing.set(previous)
        }
    }

    companion object {
        private val installing = ThreadLocal<FeatureAdapter>()
        fun current() = installing.get()
        @Volatile var finished = false
        @Volatile var startupFailure: String? = null
    }
}

internal enum class CheckState(val title: String, val attention: Boolean = false) {
    OFF("未启用"), LOADING("检测中"), ABSENT("未挂载", true), FAILED("接入失败", true),
    PARTIAL("部分适配", true), ERROR("执行异常", true), READY("待触发"),
    CALLED("已触发"), APPLIED("已执行"), VERIFIED("已验证"), UNSUPPORTED("系统不支持", true)
}

internal enum class FeatureProbe(val key: String, val adapter: FeatureAdapter, val scene: String = "",
                                 val component: LiveComponent? = null) {
    HOME_TOP("HOME_GLASS_TOP_BAR", FeatureAdapter.HOME),
    HOME_BOTTOM("HOME_GLASS_BOTTOM_BAR", FeatureAdapter.HOME),
    VIDEO_TOP("VIDEO_GLASS_TOP_BAR", FeatureAdapter.DETAIL),
    VIDEO_BOTTOM("VIDEO_GLASS_BOTTOM_BAR", FeatureAdapter.DETAIL),
    DYNAMIC("DYNAMIC_GLASS_BOTTOM_BAR", FeatureAdapter.DETAIL),
    TOP(BackToTop.KEY, FeatureAdapter.TOP),
    BACKDROP(TopBackground.KEY, FeatureAdapter.HOME),
    SCROLL("HOME_HIDE_BOTTOM_BAR", FeatureAdapter.SCROLL),
    CUSTOM("HOME_CUSTOM_BOTTOM_BAR", FeatureAdapter.CUSTOM),
    MINE(MinePageStyle.KEY, FeatureAdapter.MINE),
    STATUS("IMMERSIVE_STATUS_BAR", FeatureAdapter.STATUS),
    NAV("NAVIGATION_EDGE_TO_EDGE", FeatureAdapter.NAV),
    MEDIA("LIVE_MEDIA_NOTIFICATION", FeatureAdapter.MEDIA),
    ISLAND(MediaIslandShare.SETTING, FeatureAdapter.ISLAND),
    HISTORY(RecommendationHistory.KEY, FeatureAdapter.HISTORY),
    MENU("PLAYER_TRIPLE_SPEED_MENU", FeatureAdapter.MENU),
    SPEED("PLAYER_LONG_PRESS_SPEED", FeatureAdapter.SPEED),
    LOCK("PLAYER_LONG_PRESS_SPEED_LOCK", FeatureAdapter.LOCK, "视频"),
    STORY("PLAYER_LONG_PRESS_SPEED_LOCK", FeatureAdapter.STORY, "Story"),
    STORY_MENU("STORY_DISABLE_LONG_PRESS_MENU", FeatureAdapter.STORY_MENU),
    TIP("PLAYER_SPEED_TIP", FeatureAdapter.TIP),
    VIDEO_GESTURE("FULLSCREEN_GESTURE", FeatureAdapter.VIDEO_GESTURE, "视频"),
    LIVE_GESTURE("FULLSCREEN_GESTURE", FeatureAdapter.LIVE_GESTURE, "直播"),
    LIVE_PINCH("LIVE_FULLSCREEN_PINCH", FeatureAdapter.LIVE_PINCH),
    LIVE_SC("LIVE_SC_PANEL", FeatureAdapter.LIVE_SC),
    ANCHOR_MARQUEE(LiveNameFit.MARQUEE, FeatureAdapter.COMPONENTS),
    SWIPE("LIVE_DISABLE_VERTICAL_SWIPE", FeatureAdapter.LIVE_GESTURE),
    DRAWER("LIVE_DISABLE_MORE_DRAWER", FeatureAdapter.DRAWER),
    DIRECT("LIVE_TABLET_DIRECT_FULLSCREEN", FeatureAdapter.DIRECT),
    LEVELS("LIVE_TABLET_LEVELS", FeatureAdapter.LEVELS),
    CHAT(LiveComponent.CHAT_TOGGLE, FeatureAdapter.CHAT),
    DANMAKU_BUTTON("LIVE_DANMAKU_BUTTON_FIX", FeatureAdapter.DANMAKU_BUTTON),
    FULLSCREEN_BUTTON("LIVE_FULLSCREEN_BUTTON_SYNC", FeatureAdapter.DANMAKU_BUTTON),
    HIDE_FULLSCREEN(LiveComponent.FULLSCREEN, FeatureAdapter.DANMAKU_BUTTON),
    HIDE_FANS(LiveComponent.FANS, FeatureAdapter.COMPONENTS),
    HIDE_VOYAGE(LiveComponent.VOYAGE, FeatureAdapter.COMPONENTS),
    HIDE_AUDIENCE(LiveComponent.AUDIENCE, FeatureAdapter.COMPONENTS),
    HIDE_HOT(LiveComponent.HOT, FeatureAdapter.COMPONENTS),
    HIDE_POPULAR(LiveComponent.POPULAR, FeatureAdapter.COMPONENTS),
    HIDE_MEDAL(LiveComponent.MEDAL, FeatureAdapter.MEDAL),
    HIDE_MORE(LiveComponent.MORE, FeatureAdapter.COMPONENTS),
    HIDE_COMPANION(LiveComponent.COMPANION, FeatureAdapter.COMPONENTS),
    HIDE_PLANET(LiveComponent.PLANET, FeatureAdapter.COMPONENTS),
    HIDE_WISHLIST(LiveComponent.WISHLIST, FeatureAdapter.COMPONENTS),
    HIDE_BANNER(LiveComponent.BANNER, FeatureAdapter.COMPONENTS),
    HIDE_GIFT_BROADCAST(LiveComponent.GIFT_BROADCAST, FeatureAdapter.COMPONENTS),
    HIDE_GUARD_STICKER(LiveComponent.GUARD_STICKER, FeatureAdapter.GUARD_STICKER),
    HIDE_EFFECT(LiveComponent.EFFECT, FeatureAdapter.COMPONENTS),
    HIDE_JOIN(LiveComponent.JOIN, FeatureAdapter.JOIN),
    HIDE_LIKE(LiveComponent.LIKE, FeatureAdapter.LIKE),
    HIDE_PROMOTION(LiveComponent.PROMOTION, FeatureAdapter.COMPONENTS),
    HIDE_PANEL(LiveComponent.PANEL, FeatureAdapter.COMPONENTS),
    HIDE_QUICK_GIFT(LiveComponent.QUICK_GIFT, FeatureAdapter.COMPONENTS),
    HIDE_GIFT(LiveComponent.GIFT, FeatureAdapter.COMPONENTS),
    MEDAL("LIVE_MEDAL", FeatureAdapter.MEDAL),
    REFRESH("LIVE_MEDAL_AUTO_REFRESH", FeatureAdapter.MEDAL),
    MERGE("ENABLED", FeatureAdapter.MERGE),
    SEEK("DANMAKU_AIRBORNE", FeatureAdapter.SEEK),
    VIDEO_FPS(DanmakuFps.KEY, FeatureAdapter.FPS, "视频"),
    LIVE_FPS(DanmakuFps.KEY, FeatureAdapter.FPS, "直播"),
    TIME("COMMENT_PRECISE_TIME", FeatureAdapter.TIME),
    FILTER(CommentFilter.ENABLED, FeatureAdapter.FILTER);

    constructor(component: LiveComponent, adapter: FeatureAdapter) :
        this(LiveComponent.ENABLED, adapter, component.label, component)

    private val field get() = SettingsPages.fields.first { it.key == key }
    val title get() = field.label + if (scene.isEmpty()) "" else " · $scene"
    val group get() = when (this) {
        LIVE_GESTURE, REFRESH -> "直播"
        else -> SettingsPages.pageFor(field)
    }

    fun enabled(config: Config) = when (this) {
        VIDEO_FPS, LIVE_FPS -> DanmakuFps.target(config) != null
        MINE -> config.s(key) != "original"
        BACKDROP -> config.s(key) != TopBackground.OFF
        REFRESH -> config.b(key) && config.b(MEDAL.key)
        FULLSCREEN_BUTTON -> config.b(key) && !LiveComponent.FULLSCREEN.hidden(config)
        else -> component?.hidden(config) ?: config.b(key)
    }

    // A layout pass may run every frame. Its first successful application is sufficient.
    @Volatile private var applied = false
    private val locks = AtomicInteger()
    private val restores = AtomicInteger()
    @Volatile private var error: String? = null

    fun applied() { if (!applied) applied = true }
    fun failed(reason: String) { error = reason }
    fun speedResult(success: Boolean, restoring: Boolean) {
        if (!success) failed("倍速回读未确认")
        else if (restoring) restores.incrementAndGet() else locks.incrementAndGet()
    }

    fun snapshot(config: Config, api: Int): FeatureResult {
        val installed = adapter.attached.get()
        val callbacks = adapter.callbacks.get()
        val active = adapter.observing || installed > 0
        val locked = locks.get()
        val restored = restores.get()
        val ran = applied
        val issue = error
        val setup = adapter.problem
        val state = when {
            !enabled(config) -> CheckState.OFF
            api < 33 && group == "悬浮控件" -> CheckState.UNSUPPORTED
            issue != null -> CheckState.ERROR
            setup != null -> if (active || ran || locked + restored > 0) CheckState.PARTIAL else CheckState.FAILED
            locked + restored > 0 -> CheckState.VERIFIED
            ran -> CheckState.APPLIED
            !FeatureAdapter.finished -> CheckState.LOADING
            !active -> CheckState.ABSENT
            callbacks > 0 && !shared -> CheckState.CALLED
            else -> CheckState.READY
        }
        val detail = buildList {
            if (state == CheckState.OFF) return@buildList
            if (state == CheckState.UNSUPPORTED) { add("需要 Android 13 或更高版本"); return@buildList }
            if (shared) add("共享接入统计")
            val found = adapter.located.get()
            if (found > 0) add("唯一定位 $found")
            if (installed > 0) add("挂载 $installed")
            if (adapter.observing) add("已注册监听")
            if (installed > 0 || callbacks > 0) add("回调 $callbacks")
            if (this@FeatureProbe == LOCK || this@FeatureProbe == STORY) add("锁定 $locked · 恢复 $restored")
            if (ran) add("已执行")
            if (state == CheckState.READY || state == CheckState.CALLED) {
                when (this@FeatureProbe) {
                    STORY, LOCK -> add("长按上滑锁定，下滑恢复")
                    LIVE_GESTURE, VIDEO_GESTURE -> add("在画面中部滑动切换全屏")
                    LIVE_PINCH -> add("在全屏直播画面上双指缩放")
                    LIVE_SC -> add("在直播间接收醒目留言")
                    ANCHOR_MARQUEE -> add("进入主播昵称显示不全的直播间")
                    DANMAKU_BUTTON -> add("退出直播全屏后，出现错位时自动修复")
                    FULLSCREEN_BUTTON -> add("点击直播画面收起控制栏")
                    TIME, FILTER -> add("进入评论区后刷新检测")
                    DIRECT, CHAT, LEVELS -> add("请在平板直播间测试")
                    else -> Unit
                }
            }
            if (setup != null) add(setup)
            if (issue != null) add(issue)
            if (state == CheckState.ABSENT) add(FeatureAdapter.startupFailure ?: "未发现接入记录")
        }.joinToString(" · ")
        return FeatureResult(this, state, detail)
    }

    private val shared get() = entries.count { it.adapter == adapter } > 1
}

internal data class FeatureResult(val feature: FeatureProbe, val state: CheckState, val detail: String)

internal class FeatureReport(val version: String, val results: List<FeatureResult>) {
    val enabled = results.count { it.state != CheckState.OFF }
    val issues = results.count { it.state.attention }
    val executed = results.count { it.state == CheckState.APPLIED || it.state == CheckState.VERIFIED }
    val summary = "已启用 $enabled/${results.size}    已执行 $executed    需关注 $issues"

    fun copyText() = buildString {
        appendLine(version)
        appendLine(summary)
        results.groupBy { it.feature.group }.forEach { (group, rows) ->
            appendLine("【$group】")
            rows.forEach {
                appendLine("${it.feature.title} · ${it.state.title}")
                if (it.detail.isNotEmpty()) appendLine(it.detail)
            }
        }
    }
}
