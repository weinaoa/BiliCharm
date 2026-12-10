// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.lang.reflect.Method
import java.util.function.Supplier
import kotlin.math.abs
import kotlin.math.roundToInt

internal class ComposeHomeScroll(private val settings: Supplier<Config>) {
    private val handler = Handler(Looper.getMainLooper())
    private var active: Session? = null

    private class AppBarBinding(loader: ClassLoader) {
        val type: Class<*> = Class.forName("com.google.android.material.appbar.AppBarLayout", false, loader)
        val listenerType: Class<*> = Class.forName("com.google.android.material.appbar.AppBarLayout\$OnOffsetChangedListener", false, loader)
        val attach = type.getMethod("addOnOffsetChangedListener", listenerType)
        val detach = type.getMethod("removeOnOffsetChangedListener", listenerType)
        val range = type.getMethod("getTotalScrollRange")
        val offset = Reflector.findField(type, "currentOffset")

        fun fraction(view: View) = HomeBarSync.fraction(offset.getInt(view), range.invoke(view) as Int)
    }

    private inner class Session(val activity: Activity, private val binding: AppBarBinding) : Runnable {
        private val decor = activity.window.decorView
        private val density = activity.resources.displayMetrics.density
        private val feed = FeedMotion(decor, ViewConfiguration.get(activity).scaledTouchSlop)
        private var tab: View? = null
        private var expandedSize = 0
        private var source: View? = null
        private val listener = hostCallback(binding.listenerType, "BiliCharm home app bar") { name, _ ->
            if (name == "onOffsetChanged" && active === this && eligible()) syncAppBar()
            null
        }

        override fun run() {
            if (active !== this) return
            if (eligible() && bind()) syncAppBar() else expand()
            handler.postDelayed(this, 100)
        }

        private fun eligible(): Boolean = settings.get().b("HOME_HIDE_BOTTOM_BAR") &&
            activity.acceptsPortraitInsets() && !activity.hasKeyboardInsets()

        private fun bind(): Boolean {
            val next = activity.composeTabView(decor) ?: return false
            if (next !== tab) {
                expand()
                tab = next
                expandedSize = 0
            }
            expandedSize = maxOf(expandedSize, next.height)
            val id = activity.resources.externalIdentifier("app_bar", "id", activity.packageName)
            val newSource = decor.findViewById<View>(id)?.takeIf { binding.type.isInstance(it) }
            if (newSource !== source) {
                source?.let { binding.detach.invoke(it, listener) }
                source = newSource
                newSource?.let { binding.attach.invoke(it, listener) }
            }
            return next.isAttachedToWindow
        }

        private fun syncAppBar(): Boolean {
            val bar = source?.takeIf { it.isShown && it.isAttachedToWindow } ?: return false
            ComposeHomeHook.collapse(binding.fraction(bar))
            return true
        }

        fun touch(event: MotionEvent) {
            if (!eligible() || !bind()) {
                expand()
                return
            }
            val surface = tab ?: return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (surface.containsScreenPoint(event)) expand() else feed.begin(event, surface)
                MotionEvent.ACTION_CANCEL -> expand()
                else -> feed.update(event)
            }
        }

        fun moved(view: View, dy: Int) {
            if (!eligible() || syncAppBar()) return
            val extent = maxOf(expandedSize, (52 * density).roundToInt())
            feed.consume(view, dy, extent)?.let(ComposeHomeHook::collapse)
        }

        private fun expand() {
            feed.clear()
            ComposeHomeHook.collapse(0f)
        }

        fun close() {
            handler.removeCallbacks(this)
            source?.let { binding.detach.invoke(it, listener) }
            source = null
            expand()
        }
    }

    private class FeedMotion(private val decor: View, private val slop: Int) {
        private data class Touch(val pointer: Int, val x: Float, val y: Float)

        private val motion = DetailBarScroll()
        private val bounds = Rect()
        private val screen = IntArray(2)
        private var touch: Touch? = null
        private var list: View? = null
        private var vertical = false

        fun begin(event: MotionEvent, tab: View) {
            touch = Touch(event.getPointerId(0), event.rawX, event.rawY)
            vertical = false
            list = null
            motion.bind(tab)
            motion.touch(SystemClock.uptimeMillis())
        }

        fun update(event: MotionEvent) {
            val start = touch ?: return
            val pointer = event.findPointerIndex(start.pointer)
            if (pointer == -1 || (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == pointer)) {
                touch = null
                return
            }
            if (event.actionMasked != MotionEvent.ACTION_MOVE) return
            if (!vertical) {
                val dx = abs(event.rawX + event.getX(pointer) - event.x - start.x)
                val dy = abs(event.rawY + event.getY(pointer) - event.y - start.y)
                if (maxOf(dx, dy) < slop) return
                if (dx >= dy) {
                    touch = null
                    return
                }
                vertical = true
            }
            motion.touch(SystemClock.uptimeMillis())
        }

        fun consume(view: View, distance: Int, extent: Int): Float? {
            val start = touch ?: return null
            val now = SystemClock.uptimeMillis()
            if (!vertical || distance == 0 || !motion.hasRecentTouch(now) || view.windowToken != decor.windowToken) return null
            val owner = list
            if (owner != null) {
                if (view !== owner || !owner.isShown) return null
            } else {
                if (!view.isShown || !view.getLocalVisibleRect(bounds)) return null
                view.getLocationOnScreen(screen)
                bounds.offset(screen[0], screen[1])
                if (!bounds.contains(start.x.toInt(), start.y.toInt())) return null
                list = view
            }
            return motion.scrolled(distance, extent, !view.canScrollVertically(-1), now)
        }

        fun clear() {
            touch = null
            list = null
            motion.bind(null)
        }

    }

    fun install(application: Application): Boolean {
        val loader = application.classLoader
        val appBar = AppBarBinding(loader)
        fun type(name: String) = Class.forName(name, false, loader)
        val int = Int::class.javaPrimitiveType!!
        val recycler = type("androidx.recyclerview.widget.RecyclerView").getDeclaredMethod("dispatchOnScrolled", int, int)
        receiveScroll(recycler) { it[1] as Int }
        val scrollTypes = listOf("android.widget.ScrollView", "android.webkit.WebView", "androidx.core.widget.NestedScrollView")
        for (name in scrollTypes) {
            try {
                val changed = type(name).getDeclaredMethod("onScrollChanged", int, int, int, int)
                changed.isAccessible = true
                receiveScroll(changed) { args ->
                    val before = args[3] as Int
                    (args[1] as Int) - before
                }
            } catch (_: ReflectiveOperationException) {
                HookRuntime.log("[BiliCharm] COMPOSE_HOME_SCROLL_NOT_APPLICABLE $name")
            }
        }
        val dispatch = Activity::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        HookRuntime.hookMethod(dispatch, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val session = active ?: return
                if (p.thisObject !== session.activity) return
                val event = p.args[0] as MotionEvent
                session.touch(event)
            }
        })
        application.registerActivityLifecycleCallbacks(object : HookActivityLifecycle() {
            override fun onActivityResumed(activity: Activity) {
                if (!HostHome.matches(activity)) return
                active?.close()
                active = Session(activity, appBar).also { handler.post(it) }
            }

            override fun onActivityPaused(activity: Activity) = release(activity)
            override fun onActivityDestroyed(activity: Activity) = release(activity)
        })
        return true
    }

    private fun receiveScroll(method: Method, distance: (Array<Any?>) -> Int) {
        HookRuntime.hookMethod(method, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val session = active ?: return
                if (p.hasThrowable()) return
                session.moved(p.thisObject as View, distance(p.args))
            }
        })
    }

    private fun release(activity: Activity) {
        val session = active ?: return
        if (session.activity === activity) {
            active = null
            session.close()
        }
    }
}
