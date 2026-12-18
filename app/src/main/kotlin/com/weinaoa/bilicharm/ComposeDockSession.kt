// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.util.WeakHashMap
import java.util.function.Supplier
import kotlin.math.roundToInt

internal const val COMPOSE_VERTEX = "kntr.common.compose.launcher.VertexActivity"
internal const val UNITED_VIDEO = "com.bilibili.ship.theseus.detail.UnitedBizDetailsActivity"
internal const val UNITED_PLAYLIST = "com.bilibili.ship.theseus.playlist.UnitedPlaylistActivity"

internal class ComposeDockSession(
    val activity: Activity,
    host: ComposeHostRuntime,
    private val settings: Supplier<Config>,
    private val onCollapse: (ComposeDockSession, Float) -> Unit,
) {
    private data class DockGeometry(val keyboard: Boolean, val immersive: Boolean, val viewHeight: Int, val windowHeight: Int, val overlap: Int)

    private val reveal = host.FloatState()
    private val collapsed = host.FloatState()
    private val revision = host.FloatState()
    private val defaultBarHeight = (46f * activity.resources.displayMetrics.density).roundToInt()
    private val listScroll = TouchedListScroll(ViewConfiguration.get(activity).scaledTouchSlop)
    private val touchInset = NavigationTouchSafety.Reservation()
    private enum class ListRole { Pager, Comments }
    private val observedLists = WeakHashMap<Any, ListRole>()
    private var dock: View? = null
    private var gestureSurface: View? = null
    private var extent = 0
    private var last = 0f
    private var epoch = 0f
    private var geometry: DockGeometry? = null
    var viewport: View? = null
    val window: View get() = activity.window.decorView

    val inset: Int get() = dock?.let { ComposeBarMotion.navigationOverlap(activity, it) } ?: 0
    val immersive: Boolean get() = settings.get().b("NAVIGATION_EDGE_TO_EDGE")
    val hideOnScroll: Boolean get() = settings.get().b("HOME_HIDE_BOTTOM_BAR")
    val eligible: Boolean get() = activity.acceptsPortraitInsets()
    val keyboard: Boolean get() = activity.hasKeyboardInsets()
    val collapse: Float get() = last

    fun observeList(list: Any?) {
        if (list != null) observedLists[list] = ListRole.Comments
    }

    fun observePager(list: Any?) {
        if (list != null) observedLists[list] = ListRole.Pager
    }

    fun observes(list: Any?): Boolean = list in observedLists
    fun isPager(list: Any?): Boolean = observedLists[list] == ListRole.Pager

    fun attachedDock(): View? = dock?.takeIf { it.isAttachedToWindow && it.rootView === window }

    fun bindDock(view: View) {
        dock = view
        updateTouchProtection()
    }

    fun observeLayout() {
        revision.read()
    }

    fun renderFraction(onlyEndpoints: Boolean = false): Float {
        observeLayout()
        return if (onlyEndpoints) collapsed.read() else reveal.read()
    }

    fun measured(height: Int) { extent = height }

    fun invalidateLayout() {
        revision.update(++epoch)
    }

    fun synchronize() {
        val next = DockGeometry(keyboard, immersive, dock?.height ?: 0, window.height, inset)
        if (!eligible || next.keyboard || !hideOnScroll) resetGesture()
        if (geometry != next) {
            geometry = next
            invalidateLayout()
        }
        updateTouchProtection()
    }

    fun touch(event: MotionEvent, surfaceAtDown: () -> View?, expandOutside: Boolean = true) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val view = surfaceAtDown()
                if (view?.containsScreenPoint(event) != true) {
                    if (expandOutside) resetGesture() else listScroll.reset()
                    return
                }
                if (gestureSurface !== view && expandOutside) resetGesture()
                gestureSurface = view
                listScroll.begin(event, view)
            }
            MotionEvent.ACTION_CANCEL -> resetGesture()
            else -> listScroll.update(event)
        }
    }

    fun scrolled(list: Any?, delta: Float, atTop: () -> Boolean) {
        if (list !in observedLists || gestureSurface?.isShown != true) return
        if (eligible && hideOnScroll && !keyboard) {
            listScroll.consumeListDelta(delta, extent.coerceAtLeast(defaultBarHeight), atTop)?.let(::setCollapse)
        }
    }

    fun resetGesture() {
        listScroll.reset()
        gestureSurface = null
        setCollapse(0f)
    }

    fun pause() {
        resetGesture()
        touchInset.release()
        viewport?.requestLayout()
    }

    private fun setCollapse(fraction: Float) {
        if (kotlin.math.abs(last - fraction) < .0001f) return
        last = fraction
        reveal.update(fraction)
        collapsed.update(if (fraction >= .999f) 1f else 0f)
        onCollapse(this, fraction)
        updateTouchProtection()
    }

    private fun updateTouchProtection() {
        val view = attachedDock()
        if (view == null || !eligible || !immersive || keyboard) {
            touchInset.release()
            return
        }
        val overlap = inset
        val height = extent.takeIf { it > 0 } ?: defaultBarHeight
        val available = (height - overlap).coerceAtLeast(1)
        val visibleControls = !hideOnScroll || ((1f - last) * available).roundToInt() > 0
        touchInset.place(view, if (visibleControls) overlap else 0)
    }
}

internal class ComposeDockSessions(
    host: ComposeHostRuntime,
    settings: Supplier<Config>,
    private val owners: Set<String>,
    private val synchronizeDock: (ComposeDockSession) -> Unit = {},
    private val pauseDock: ((ComposeDockSession) -> Unit)? = null,
    private val releaseDock: (ComposeDockSession) -> Unit = {},
    onCollapse: (ComposeDockSession, Float) -> Unit = { _, _ -> },
) : HookActivityLifecycle() {
    private val states = WeakHashMap<Activity, ComposeDockSession>()
    private val create = { activity: Activity -> ComposeDockSession(activity, host, settings, onCollapse) }
    private val handler = Handler(Looper.getMainLooper())
    var current: ComposeDockSession? = null
        private set
    private val tick = object : Runnable {
        override fun run() {
            val session = current ?: return
            session.synchronize()
            synchronizeDock(session)
            handler.postDelayed(this, 100L)
        }
    }

    fun refreshDock(session: ComposeDockSession) {
        if (current === session) synchronizeDock(session)
    }

    fun attachedDock(activity: Activity): View? = states[activity]?.attachedDock()

    fun install(application: Application, touch: (ComposeDockSession, MotionEvent) -> Unit) {
        application.registerActivityLifecycleCallbacks(this)
        Reflector.findAndHookMethod(Activity::class.java, "dispatchTouchEvent", MotionEvent::class.java, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val session = current ?: return
                if (p.thisObject === session.activity) touch(session, p.args[0] as MotionEvent)
            }
        })
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        if (activity.javaClass.name in owners) activate(activity, false)
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity.javaClass.name in owners) activate(activity, true)
    }

    private fun activate(activity: Activity, start: Boolean) {
        val session = states.getOrPut(activity) { create(activity) }
        if (current !== session) current?.let(::pause)
        current = session
        handler.removeCallbacks(tick)
        if (start) {
            session.invalidateLayout()
            handler.post(tick)
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (current?.activity === activity) {
            current = null
            handler.removeCallbacks(tick)
        }
        states[activity]?.let(::pause)
    }

    private fun pause(session: ComposeDockSession) {
        if (pauseDock == null) session.pause() else pauseDock.invoke(session)
    }

    // During a transition the outgoing window is still drawn after onPause.
    override fun onActivityStopped(activity: Activity) {
        if (pauseDock == null) return
        // A stopped Compose destination keeps its composition. Returning to it may
        // skip the toolbar entirely, so retain its binding until the window dies.
        states[activity]?.pause()
    }

    override fun onActivityDestroyed(activity: Activity) {
        onActivityPaused(activity)
        onActivityStopped(activity)
        states.remove(activity)?.let(releaseDock)
    }
}

internal class ComposeLazyListBinding(host: ComposeHostRuntime, dex: HostDex) {
    val list = host.type("androidx.compose.foundation.lazy.LazyListState")
    private val scroll = dex.method("Compose lazy list delta") {
        matcher {
            declaredClass(list)
            name("onScroll\$", org.luckypray.dexkit.query.enums.StringMatchType.StartsWith)
            paramTypes("float"); returnType("float")
        }
    }.getMethodInstance(dex.loader)
    private val backwards = list.getMethod("getCanScrollBackward")
    private val render = dex.method("comment list content") {
        searchPackages("kntr.common.comment.page.ui")
        matcher {
            name("invoke")
            paramTypes(Any::class.java, Any::class.java)
            usingStrings("kntr.common.comment.page.ui.CommentListContent.<anonymous>.<anonymous> (")
        }
    }.getMethodInstance(dex.loader)
    private val commentState = render.declaringClass.declaredFields.single { it.type == list }.apply { isAccessible = true }

    fun track(sessions: ComposeDockSessions) {
        HookRuntime.hookMethod(render, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                sessions.current?.observeList(commentState.get(p.thisObject))
            }
        })
        HookRuntime.hookMethod(scroll, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val consumed = (p.result as? Number)?.toFloat() ?: return
                sessions.current?.scrolled(p.thisObject, consumed) { backwards.invoke(p.thisObject) == false }
            }
        })
    }
}
