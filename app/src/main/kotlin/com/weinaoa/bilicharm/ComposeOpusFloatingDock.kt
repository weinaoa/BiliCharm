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
    private val firstPlacement: () -> Unit,
) {
    private var bounds: Rect? = null
    private var actions = emptyList<SoftDetailAction>()
    private var selection: NativeActionSelection? = null
    private var lastRead = 0L
    private var overlay: FloatingDockOverlay? = null
    private var dock: SoftDetailDock? = null
    // Keep the measured strip available to accessibility without painting it for
    // the few frames between the first placement and action verification.
    private val deadline = SystemClock.uptimeMillis() + 600L
    var minimumHeight = plannedHeight(session.window, settings())
        private set
    val replacesNative: Boolean get() = minimumHeight > 0
    val hasPlacedDock: Boolean
        get() = overlay?.surface()?.let { it.isLaidOut && !it.isLayoutRequested } == true

    fun pause() {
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
        if (first) source.post { firstPlacement() }
    }

    fun updateSelection(value: NativeActionSelection?) {
        if (selection == value) return
        selection = value
        lastRead = 0L
    }

    fun synchronize() {
        val activity = session.activity
        val config = settings()
        if (!config.b("HOME_GLASS_BOTTOM_BAR") || !session.eligible || !source.isAttachedToWindow) {
            release()
            return
        }
        // Prepare actions during the entrance transition, but never paint over
        // the editor between IME dismissal and the return of window focus.
        val keyboard = session.keyboard
        val visible = !keyboard && session.window.hasWindowFocus()
        if (!keyboard && session.collapse <= .01f &&
            ((dock == null && replacesNative) || SystemClock.uptimeMillis() - lastRead >= 360)) readActions()
        if (dock == null && actions.isEmpty() && replacesNative && SystemClock.uptimeMillis() >= deadline) {
            CompatibilityDiagnostics.record("OPUS_FLOATING_INITIAL_BIND_TIMEOUT")
            release()
            return
        }
        if (dock == null && !keyboard && actions.isNotEmpty()) {
            val host = FloatingDockOverlay(activity)
            overlay = host
            dock = SoftDetailDock(activity, source, host.content(), dynamic = true, composeActions = { actions })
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
        host.visible(visible)
        host.interactive(visible)
        surface.layout(sides?.left ?: 0, sides?.right ?: 0, safe, parameters)
        val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        surface.appearance(dark, config.b("HOME_FLOATING_GLASS_EFFECTS"), FloatingBarColors.selected(activity, config),
            config.s("HOME_GLASS_COLOR_MODE") == "theme")
        host.layout(safe, parameters.lift, height)
        surface.sampling(visible && session.collapse < .999f)
    }

    private fun readActions() {
        val region = bounds ?: return
        lastRead = SystemClock.uptimeMillis()
        val entries = SoftDetailAction.read(source, region, selection)
        if (entries.isNotEmpty()) actions = entries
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
