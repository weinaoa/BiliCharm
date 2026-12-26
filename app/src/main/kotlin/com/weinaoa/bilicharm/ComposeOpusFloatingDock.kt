// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.content.res.Configuration
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import androidx.annotation.RequiresApi
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets

/** Presents a Compose toolbar whose actions live in the page-wide AndroidComposeView. */
@RequiresApi(33)
internal class ComposeOpusFloatingDock(
    private val session: ComposeDockSession,
    val source: View,
    private val settings: () -> Config,
    private val reply: Boolean = false,
    private val firstPlacement: () -> Unit,
) {
    private var bounds: Rect? = null
    private var actions = emptyList<SoftDetailAction>()
    private var selection: NativeActionSelection? = null
    private var lastRead = 0L
    private val count = ToolbarActionCount()
    private var actionsVerified = false
    private var overlay: FloatingDockOverlay? = null
    private var dock: SoftDetailDock? = null
    // Keep the measured strip available to accessibility without painting it for
    // the few frames between the first placement and action verification.
    private var deadline = SystemClock.uptimeMillis() + 1800L
    var minimumHeight = plannedHeight(session.window, settings())
        private set
    val replacesNative: Boolean get() = minimumHeight > 0
    val hasPlacedDock: Boolean
        get() = overlay?.surface()?.let { it.isLaidOut && !it.isLayoutRequested } == true

    fun pause() {
        if (dock != null) deadline = Long.MAX_VALUE
        overlay?.interactive(false)
        dock?.sampling(false)
    }

    fun move(fraction: Float) {
        overlay?.collapse(fraction)
    }

    fun placed(region: Rect) {
        if (session.collapse > 0.01f || region.width() < source.width * .65f || region.height() <= 0) return
        val first = bounds == null
        bounds = region
        if (first) {
            deadline = SystemClock.uptimeMillis() + 1200L
            source.post { firstPlacement() }
        }
    }

    private var replyReady = true

    fun bindReply(label: String, callback: Any, invoke: java.lang.reflect.Method, ready: Boolean?) {
        // The inner composable can restart without its parent.
        val previous = replyReady
        if (ready != null) replyReady = ready
        // The native input and emoji targets share Function1<Boolean, Unit>.
        fun action(text: String, emoji: Boolean) = SoftDetailAction(source, null, -1, Rect(), text, false, replyReady,
            click = {
                if (replyReady && session.window.hasWindowFocus() && !session.keyboard) {
                    runCatching { invoke.invoke(callback, emoji) }
                        .onFailure { HookRuntime.log("COMMENT_DOCK_ACTION_FAILED $it") }
                }
            })
        actions = listOf(action(if (replyReady) label else "", false), action("表情", true))
        if (previous != replyReady) source.post { dock?.refresh(true) }
    }

    fun updateSelection(value: NativeActionSelection?) {
        if (selection == value) return
        selection = value
        lastRead = 0L
    }

    fun synchronize() {
        val activity = session.activity
        val config = settings()
        if (!config.b("DYNAMIC_GLASS_BOTTOM_BAR") || !session.eligible || !source.isAttachedToWindow) {
            release()
            return
        }
        // Ignore incomplete semantics while a dialog owns the window.
        val keyboard = session.keyboard
        val visible = !keyboard && session.window.hasWindowFocus()
        if (!reply && replacesNative && visible && session.collapse <= .01f &&
            (!actionsVerified || SystemClock.uptimeMillis() - lastRead >= 360)) readActions()
        if (visible && dock == null && actions.isEmpty() && replacesNative && SystemClock.uptimeMillis() >= deadline) {
            CompatibilityDiagnostics.record("OPUS_FLOATING_INITIAL_BIND_TIMEOUT")
            release()
            return
        }
        if (dock == null && !keyboard && actions.isNotEmpty()) {
            val host = FloatingDockOverlay(activity)
            overlay = host
            dock = SoftDetailDock(activity, source, host.content(), dynamic = !reply,
                composeActions = { actions }, page = if (reply) "评论详情" else "动态",
                verifyClick = {
                    if (!reply) readActions()
                    reply || actionsVerified
                })
            session.invalidateLayout()
        }
        val host = overlay ?: return
        val surface = dock ?: return
        val windowInsets = session.window.rootWindowInsets
        val safe = windowInsets?.let {
            maxOf(it.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                it.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
        } ?: 0
        val sides = windowInsets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val parameters = SoftGlassParameters.from(config)
        val height = parameters.geometryFor(NavigationBarGeometryTargets.DYNAMIC).heightDp.takeIf { it > 0f } ?: 54f
        val density = source.resources.displayMetrics.density
        val reserve = NavigationHostMetrics.controlsHeight(height, safe, parameters.lift, density)
        if (reserve != minimumHeight) {
            minimumHeight = reserve
            session.invalidateLayout()
        }
        SoftGlassRuntime.update(config)
        host.collapse(if (session.hideOnScroll) session.collapse else 0f)
        // Dialogs cover the retained dock. Focus only controls dispatch.
        host.visible(true)
        host.interactive(visible)
        surface.layout(sides?.left ?: 0, sides?.right ?: 0, safe, parameters)
        val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        surface.appearance(dark, config.b("HOME_FLOATING_GLASS_EFFECTS"), FloatingBarColors.selected(activity, config, dark),
            config.s("HOME_GLASS_COLOR_MODE") == "theme")
        host.layout(safe, parameters.lift, height)
        surface.sampling(session.collapse < .999f)
        if (actionsVerified) FeatureProbe.DYNAMIC.applied()
    }

    private fun readActions() {
        val region = bounds ?: return
        lastRead = SystemClock.uptimeMillis()
        val entries = SoftDetailAction.read(source, region, selection)
        actionsVerified = count.accept(actions.size, entries.size, lastRead)
        if (actionsVerified) {
            deadline = Long.MAX_VALUE
            actions = entries
            dock?.refresh(true)
        }
        // Do not retain an inert overlay if the host has permanently replaced its actions.
        if (!actionsVerified && deadline == Long.MAX_VALUE) deadline = lastRead + 1800L
        if (!actionsVerified && dock != null && lastRead >= deadline) {
            FeatureProbe.DYNAMIC.failed("动态操作按钮识别失败")
            CompatibilityDiagnostics.record("OPUS_FLOATING_ACTIONS_LOST")
            release()
        }
        CompatibilityDiagnostics.record("OPUS_FLOATING_ACTIONS verified=${entries.size}")
    }

    fun release() {
        if (dock != null || replacesNative) {
            dock?.release()
            overlay?.release()
            dock = null
            overlay = null
            minimumHeight = 0
            session.invalidateLayout()
        }
        actions = emptyList()
    }

    companion object {
        fun plannedHeight(window: View, config: Config): Int {
            val safe = window.rootWindowInsets?.let {
                maxOf(it.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                    it.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom)
            } ?: 0
            val parameters = SoftGlassParameters.from(config)
            val height = parameters.geometryFor(NavigationBarGeometryTargets.DYNAMIC).heightDp.takeIf { it > 0f } ?: 54f
            return NavigationHostMetrics.controlsHeight(height, safe, parameters.lift, window.resources.displayMetrics.density)
        }
    }
}
