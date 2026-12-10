// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import java.util.ArrayDeque
import java.util.IdentityHashMap
import java.util.WeakHashMap

internal object PlaybackDiagnostics {
    private val activeWindows = WeakHashMap<Window, Observer>()
    private val hosts = setOf(UNITED_VIDEO, UNITED_PLAYLIST, STORY_ACTIVITY)

    fun allowFrame(activity: Activity, changed: Boolean): Boolean = when {
        !changed -> true
        activity.javaClass.name in hosts -> {
            activeWindows[activity.window]?.layoutAdjusted()
            true
        }
        else -> false
    }

    fun install(app: Application) {
        val isMainProcess = Build.VERSION.SDK_INT < 28 || app.packageName == Application.getProcessName()
        if (!isMainProcess) return

        val touch = Activity::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        HookRuntime.hookMethod(touch, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val observer = activeWindows[(p.thisObject as Activity).window] ?: return
                observer.touch(p.args[0] as MotionEvent)
            }
        })
        val attrs = Window::class.java.getMethod("setAttributes", WindowManager.LayoutParams::class.java)
        HookRuntime.hookMethod(attrs, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val requested = p.args.first() as WindowManager.LayoutParams
                activeWindows[p.thisObject as Window]?.windowChanged(requested)
            }
        })
        app.registerActivityLifecycleCallbacks(object : HookActivityLifecycle() {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                if (activity.javaClass.name !in hosts) return
                val observer = Observer(activity)
                activeWindows[activity.window] = observer
                observer.attach()
            }

            override fun onActivityResumed(activity: Activity) { activeWindows[activity.window]?.resume() }

            override fun onActivityPaused(activity: Activity) { activeWindows[activity.window]?.pause() }

            override fun onActivityDestroyed(activity: Activity) {
                activeWindows.remove(activity.window)?.close()
                DiagnosticLogs.destroyed(activity)
            }
        })
    }

    private class Observer(private val activity: Activity) {
        private val decor get() = activity.window.decorView
        private val surfaceListeners = IdentityHashMap<SurfaceHolder, SurfaceHolder.Callback>()
        private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { sampleLayout() }
        private var nextMoveReport: Long? = null
        private val holding get() = nextMoveReport != null
        private var lastGeometry = 0L
        private var lastWindow = 0L
        private var lastDraw = 0L
        private data class WindowState(val flags: Int, val softInput: Int, val width: Int, val height: Int,
                                       val fit: Int?, val cutout: Int?)

        private var attributes: WindowState? = null
        private var geometry: String? = null
        private var pendingWrites = 0

        fun attach() {
            decor.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            DiagnosticLogs.record("ACTIVITY", "created ${activity.javaClass.name}")
        }

        fun resume() {
            DiagnosticLogs.record("ACTIVITY", "resumed ${activity.javaClass.name}")
            sampleLayout()
        }

        fun pause() {
            DiagnosticLogs.record("ACTIVITY", "paused ${activity.javaClass.name} holding=$holding")
            nextMoveReport = null
        }

        fun touch(event: MotionEvent) {
            val at = event.eventTime
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (at < (nextMoveReport ?: return)) return
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> nextMoveReport = null
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
                val start = if (event.actionMasked == MotionEvent.ACTION_DOWN) event.downTime else at
                nextMoveReport = start + 2_000L
            }
            val name = MotionEvent.actionToString(event.actionMasked)
            DiagnosticLogs.record("PLAYER_TOUCH", "pointers=${event.pointerCount} action=$name elapsed=${at - event.downTime}")
        }

        fun windowChanged(params: WindowManager.LayoutParams) {
            val modern = Build.VERSION.SDK_INT >= 30
            val state = WindowState(params.flags, params.softInputMode, params.width, params.height,
                if (modern) params.fitInsetsTypes else null, if (modern) params.layoutInDisplayCutoutMode else null)
            val count = ++pendingWrites
            val now = SystemClock.uptimeMillis()
            if (attributes == state && now - lastWindow < 2_000L) return
            attributes = state
            lastWindow = now
            pendingWrites = 0

            val origin = Thread.currentThread().stackTrace.firstOrNull {
                !it.className.startsWith(PlaybackDiagnostics::class.java.name) &&
                    (it.className.startsWith(BuildConfig.APPLICATION_ID) || it.className.startsWith("com.bilibili."))
            }
            val report = buildString {
                append("size=${state.width}x${state.height} flags=${state.flags} soft=${state.softInput}")
                state.fit?.let { append(" fit=$it cutout=${state.cutout}") }
                append(" writes=$count holding=$holding")
                origin?.let { append(" source=${it.className}.${it.methodName}") }
            }
            DiagnosticLogs.record("PLAYER_WINDOW", report)
        }

        fun layoutAdjusted() {
            val now = SystemClock.uptimeMillis()
            if (now - lastDraw < 1000) return
            lastDraw = now
            DiagnosticLogs.record("PLAYER_DRAW", "layoutChanged=true frameDrawn=true holding=$holding")
        }

        private fun sampleLayout() {
            val now = SystemClock.uptimeMillis()
            if (now - lastGeometry < 500) return
            lastGeometry = now
            val root = decor
            val orientation = activity.resources.configuration.orientation
            val shape = "decor=${root.width}x${root.height} ui=${root.systemUiVisibility} orientation=$orientation focused=${activity.hasWindowFocus()}"
            if (geometry != shape) {
                geometry = shape
                DiagnosticLogs.record("PLAYER_LAYOUT", shape)
            }
            val traverse = ArrayDeque<Pair<View, Int>>().apply { add(root to 0) }
            val seen = mutableSetOf<SurfaceHolder>()
            var visited = 0
            while (traverse.isNotEmpty() && visited++ < 350) {
                val (view, depth) = traverse.removeFirst()
                if (view is SurfaceView) {
                    seen.add(view.holder)
                    observeSurface(view)
                }
                if (view is ViewGroup && depth < 12) {
                    for (position in 0 until view.childCount) traverse.addLast(view.getChildAt(position) to (depth + 1))
                }
            }
            if (traverse.isEmpty()) {
                val cursor = surfaceListeners.entries.iterator()
                while (cursor.hasNext()) {
                    val (holder, listener) = cursor.next()
                    if (holder !in seen) {
                        holder.removeCallback(listener)
                        cursor.remove()
                    }
                }
            }
        }

        private fun observeSurface(view: SurfaceView) {
            val holder = view.holder
            if (holder in surfaceListeners) return
            val listener = object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    surfaceEvent("created", "valid=${holder.surface.isValid}")
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    val dimensions = "${width}x$height"
                    surfaceEvent("changed", "$dimensions format=$format holding=$holding")
                }

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    surfaceEvent("destroyed", "holding=$holding")
                }
            }
            holder.addCallback(listener)
            surfaceListeners[holder] = listener
            surfaceEvent("attached", "${view.width}x${view.height} valid=${holder.surface.isValid}")
        }

        private fun surfaceEvent(event: String, detail: String) {
            DiagnosticLogs.record("PLAYER_SURFACE", "$event $detail")
        }

        fun close() {
            decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layoutListener)
            surfaceListeners.forEach { (holder, listener) -> holder.removeCallback(listener) }
            surfaceListeners.clear()
        }
    }
}
