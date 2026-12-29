// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebView
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.annotation.RequiresApi
import java.util.function.Supplier
import kotlin.math.abs
import kotlin.math.roundToInt
import org.luckypray.dexkit.query.enums.StringMatchType

@RequiresApi(33)
internal class BackToTopHook(private val settings: Supplier<Config>) : HookActivityLifecycle() {
    private var activity: Activity? = null
    private var session: Session? = null

    fun install(app: Application, dex: HostDex): Boolean {
        val touch = object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val current = activity ?: return
                if (current.javaClass.name == STORY_ACTIVITY) return
                val window = when (val owner = param.thisObject) {
                    current -> current.window
                    is Dialog -> owner.window
                    else -> null
                } ?: return
                val root = window.peekDecorView() as? FrameLayout ?: return
                val event = param.args[0] as MotionEvent
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    if (session?.root !== root) release()
                    if (!settings.get().b(BackToTop.KEY) || current.isFinishing ||
                        current.isInPictureInPictureMode || !root.hasWindowFocus()) return release()
                    if (session == null) session = Session(current, root)
                }
                session?.takeIf { it.root === root }?.touch(event)
            }
        }
        for (type in listOf(Activity::class.java, Dialog::class.java)) {
            Reflector.findAndHookMethod(type, "dispatchTouchEvent", MotionEvent::class.java, touch)
        }
        runCatching {
            val binding = BackToTopScroll.Recycler(dex.loader.loadClass("androidx.recyclerview.widget.RecyclerView"))
            HookRuntime.hookMethod(binding.dispatch, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val state = session ?: return
                    val dy = param.args[1] as Int
                    if (dy == 0 || param.hasThrowable() || !state.tracking()) return
                    val view = param.thisObject as View
                    if (state.owns(view)) state.moved(view, dy.toFloat()) { binding.target(view) }
                }
            })
        }.onFailure { HookRuntime.log("BACK_TO_TOP_RECYCLER_UNAVAILABLE: $it") }
        for (name in BackToTop.lazyTypes) {
            runCatching {
                val type = dex.loader.loadClass("androidx.compose.foundation.lazy.$name")
                val method = dex.method(BackToTop.query(name)) {
                    matcher {
                        declaredClass(type)
                        name("onScroll\$", StringMatchType.StartsWith)
                        paramTypes("float")
                        returnType("float")
                    }
                }.getMethodInstance(dex.loader)
                val binding = BackToTopScroll.Lazy(type)
                HookRuntime.hookMethod(method, object : MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (Looper.myLooper() != Looper.getMainLooper()) return
                        val state = session ?: return
                        val owner = state.compose ?: return
                        val list = param.thisObject ?: return
                        val distance = (param.result as? Float) ?: return
                        if (distance != 0f && state.tracking()) state.moved(list, -distance) { binding.target(owner, list) }
                    }
                })
            }.onFailure { HookRuntime.log("BACK_TO_TOP_${name}_UNAVAILABLE: $it") }
        }
        StartupActivities.attach(app, this)
        return true
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity !== this.activity) release()
        this.activity = activity
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity !== this.activity) return
        release()
        this.activity = null
    }

    private fun release() {
        session?.close()
        session = null
    }

    private inner class Session(val host: Activity, val root: FrameLayout) :
        ViewTreeObserver.OnScrollChangedListener, ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private val slop = ViewConfiguration.get(host).scaledTouchSlop
        private val motion = BackToTop((96 * host.resources.displayMetrics.density).roundToInt())
        private val previous = ScrollReturn()
        private val scope = BackToTopPages(host, root)
        private var x = 0f
        private var y = 0f
        private var vertical = false
        private var pending = false
        private var until = 0L
        private var target: BackToTopScroll? = null
        private var overlay: BackToTopOverlay? = null
        private var animator: ValueAnimator? = null
        private val timeout = Runnable { hide() }
        private val offsets = mutableMapOf<View, Int>()
        private var web: BackToTopWeb? = null
        private val bounds = Rect()
        private val origin = IntArray(2)
        private val pages = mutableListOf<WebView>()
        var compose: View? = null
        private var failed = false

        init {
            root.addOnAttachStateChangeListener(this)
            root.viewTreeObserver.addOnScrollChangedListener(this)
            root.viewTreeObserver.addOnPreDrawListener(this)
        }

        fun tracking() = vertical && SystemClock.uptimeMillis() <= until

        fun touch(event: MotionEvent) {
            if (failed) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    web?.close()
                    web = null
                    animator?.cancel()
                    pending = false
                    vertical = false
                    if (overlay?.hit(event) == true) {
                        root.removeCallbacks(timeout)
                        return
                    }
                    if (target?.let { previous.available(it.identity) } == true) hide()
                    if (scope.onMine()) return hide()
                    if (root.rootWindowInsets?.let(root::keyboardIsVisible) != false) return hide()
                    x = event.rawX
                    y = event.rawY
                    root.getLocationOnScreen(origin)
                    pages.clear()
                    offsets.clear()
                    compose = null
                    pending = true
                    collect(root)
                    val page = pages.singleOrNull()
                    if (page != null && page.settings.javaScriptEnabled) {
                        web = BackToTopWeb(page, x, y, { pending || tracking() }) { list, dy ->
                            if (tracking()) moved(list.identity, dy) { list }
                        }.also { it.run() }
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pending) {
                        val dx = abs(event.rawX - x)
                        val dy = abs(event.rawY - y)
                        if (maxOf(dx, dy) < slop) return
                        pending = false
                        vertical = dy > dx
                        if (vertical) resumeDrag() else hide()
                    }
                    if (vertical) until = event.eventTime + BackToTop.IDLE_MS
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                    vertical = false
                    pending = false
                    hide()
                }
                MotionEvent.ACTION_UP -> {
                    if (pending) hide()
                    else if (overlay?.shown == true) deferHide()
                    pending = false
                }
            }
        }

        fun owns(view: View): Boolean = view.rootView === root && view.isShown &&
            view.getGlobalVisibleRect(bounds) && bounds.contains((x - origin[0]).toInt(), (y - origin[1]).toInt())

        // The app bar can consume a short drag before RecyclerView dispatches any scroll.
        // Compose and web panels share a host view, so wait for their actual list callback.
        private fun resumeDrag() {
            val list = target ?: return
            if (list.identity !== list.view || list.view is WebView || !motion.canReveal(list.identity)) return
            try {
                if (!root.hasWindowFocus() || !owns(list.view) || scope.excluded(list.view)) return
                if (list.top()) {
                    motion.reset()
                    hide()
                } else show()
            } catch (error: Exception) {
                fail(error)
            }
        }

        private fun collect(view: View) {
            if (view !is ViewGroup || view is GlassTouchFrame || view.alpha <= 0f || !owns(view)) return
            if (view is WebView) pages.add(view)
            when {
                view is ScrollView || view is WebView || view is AbsListView ||
                    view.javaClass.name == "com.bilibili.bplus.followinglist.page.opus.OpusNestedScrollParent" ||
                    generateSequence<Class<*>>(view.javaClass) { it.superclass }.any {
                        it.name == "androidx.core.widget.NestedScrollView"
                    } -> offsets[view] = offset(view)
                view.javaClass.name == "androidx.compose.ui.platform.AndroidComposeView" -> {
                    if (compose == null && view.height >= root.height / 4) compose = view
                }
            }
            for (i in view.childCount - 1 downTo 0) collect(view.getChildAt(i))
        }

        private fun offset(view: View): Int {
            if (view !is AbsListView) return view.scrollY
            return view.firstVisiblePosition * view.height - (view.getChildAt(0)?.top ?: 0)
        }

        override fun onScrollChanged() {
            if (!tracking()) return
            for (entry in offsets.entries) {
                val view = entry.key
                val now = offset(view)
                val dy = now - entry.setValue(now)
                if (dy != 0) moved(view, dy.toFloat()) {
                    if (view is AbsListView) BackToTopScroll.list(view) else BackToTopScroll(view)
                }
            }
        }

        fun moved(key: Any, distance: Float, resolve: () -> BackToTopScroll?) {
            if (failed || !distance.isFinite()) return
            try {
                val next = target?.takeIf { it.identity === key } ?: resolve() ?: return
                if (!next.visible(root) || !root.hasWindowFocus()) return
                if (scope.excluded(next.view) || scope.onMine()) {
                    motion.reset()
                    target = null
                    return hide()
                }
                target = next
                until = SystemClock.uptimeMillis() + BackToTop.IDLE_MS
                val source = if (key is BackToTopWeb) next.view else key
                if (!motion.moved(source, distance, next.top(), next.currentDepth)) return hide()
                show()
            } catch (error: Exception) {
                fail(error)
            }
        }

        private fun show() {
            val config = settings.get()
            if (!config.b(BackToTop.KEY)) return hide()
            if (overlay?.config !== config) {
                overlay?.release()
                overlay = BackToTopOverlay(host, root, config, ::onButton)
            }
            val list = target ?: return
            overlay?.show(previous.available(list.identity))
            if (overlay?.shown == true) scope.onShown(list.view)
            deferHide()
        }

        private fun onButton() {
            val list = target ?: return
            vertical = false
            motion.reset()
            if (!list.visible(root) || !root.hasWindowFocus() || scope.onMine() ||
                scope.excluded(list.view) || !settings.get().b(BackToTop.KEY)) return hide()
            try {
                if (previous.available(list.identity)) {
                    animator?.cancel()
                    if (previous.consume(list.identity)) show() else hide()
                    return
                }
                val action = runCatching { list.bookmark() }.onFailure {
                    HookRuntime.log("BACK_TO_TOP_BOOKMARK_UNAVAILABLE: $it")
                }.getOrNull()
                previous.remember(list.identity, action)
                animator = list.animate(root, ::fail)
                runCatching { BackToTopScroll.expandHeader(list.view) }
                    .onFailure { HookRuntime.log("BACK_TO_TOP_HEADER_UNAVAILABLE: $it") }
                if (previous.available(list.identity)) show() else hide()
                FeatureProbe.TOP.applied()
            } catch (error: Exception) {
                fail(error)
            }
        }

        private fun deferHide() {
            root.removeCallbacks(timeout)
            val returning = target?.let { previous.available(it.identity) } == true
            root.postDelayed(timeout, if (returning) BackToTop.RETURN_MS else BackToTop.IDLE_MS)
        }

        private fun hide() {
            previous.clear()
            root.removeCallbacks(timeout)
            overlay?.hide()
        }

        override fun onPreDraw(): Boolean {
            if (failed) return true
            try {
                if (!settings.get().b(BackToTop.KEY)) {
                    if (session === this) release()
                    return true
                }
                scope.sync()
                if (overlay?.shown == true && (!root.hasWindowFocus() || target?.visible(root) != true ||
                        root.rootWindowInsets?.let(root::keyboardIsVisible) == true || scope.onMine())) hide()
            } catch (error: Exception) {
                fail(error)
            }
            return true
        }

        private fun fail(error: Throwable) {
            failed = true
            scope.release()
            hide()
            FeatureProbe.TOP.failed(error.javaClass.simpleName)
            HookRuntime.log("BACK_TO_TOP_BYPASS: $error")
        }

        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            if (session === this) release()
        }

        fun close() {
            web?.close()
            previous.clear()
            scope.release()
            root.removeCallbacks(timeout)
            root.removeOnAttachStateChangeListener(this)
            root.viewTreeObserver.takeIf { it.isAlive }?.run {
                removeOnPreDrawListener(this@Session)
                removeOnScrollChangedListener(this@Session)
            }
            animator?.cancel()
            overlay?.release()
        }
    }
}
