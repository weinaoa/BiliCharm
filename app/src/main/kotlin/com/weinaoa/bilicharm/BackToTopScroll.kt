// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.animation.ValueAnimator
import android.graphics.Rect
import android.os.Parcelable
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.AbsListView

/** The host owns its AndroidX classes. Never cast its lists to the module's copies. */
internal class BackToTopScroll(
    val view: View,
    val identity: Any = view,
    private val atStart: () -> Boolean = { !view.canScrollVertically(-1) },
    // Read-only. The animation's offset calculation may jump a long list closer to the top.
    val currentDepth: () -> Int = { view.scrollY },
    private val offset: () -> Int = currentDepth,
    private val step: (Int) -> Unit = { view.scrollBy(0, -it) },
    private val stop: () -> Unit = {},
    private val finish: () -> Unit = { view.scrollTo(view.scrollX, 0) },
    private val webReturn: (() -> Unit)? = null,
    private val save: () -> (() -> Boolean)? = {
        val y = view.scrollY
        val url = (view as? android.webkit.WebView)?.url
        if (y <= 0) null else ({
            val same = (view as? android.webkit.WebView)?.url == url
            if (same) view.scrollTo(view.scrollX, y)
            same
        })
    }
) {
    fun visible(root: View) = view.rootView === root && view.isShown && view.isAttachedToWindow &&
        view.getGlobalVisibleRect(Rect())
    fun top() = atStart()

    // Capture before offset() can fast-forward a distant list to item 1.
    fun bookmark(): (() -> Boolean)? {
        stop()
        val restore = save() ?: return null
        val bar = runCatching { appBar(view) }.getOrNull()?.takeIf { it.top < 0 }
        return {
            stop()
            restore().also { restored ->
                if (restored && bar != null && bar.isAttachedToWindow && bar.rootView === view.rootView)
                    setExpanded(bar, false, false)
            }
        }
    }

    fun animate(root: View, failure: (Throwable) -> Unit): ValueAnimator? {
        webReturn?.let { it(); return null }
        stop()
        val distance = offset().coerceAtLeast(1)
        var previous = 0
        return ValueAnimator.ofInt(0, distance).apply {
            duration = 320L
            interpolator = DecelerateInterpolator()
            addUpdateListener { frame ->
                try {
                    if (!visible(root) || !root.hasWindowFocus()) {
                        frame.cancel()
                        return@addUpdateListener
                    }
                    val next = frame.animatedValue as Int
                    if (next > previous && !atStart()) step(next - previous)
                    previous = next
                    if (frame.animatedFraction >= 1f && !atStart()) finish()
                } catch (error: Exception) {
                    frame.cancel()
                    failure(error)
                }
            }
            start()
        }
    }

    class Recycler(type: Class<*>) {
        val dispatch = type.getDeclaredMethod("dispatchOnScrolled", Integer.TYPE, Integer.TYPE)
        private val halt = type.getMethod("stopScroll")
        private val position = type.getMethod("scrollToPosition", Integer.TYPE)
        private val pixels = type.getMethod("computeVerticalScrollOffset")

        // Let the host manager account for padding, margins, decorations and grid spans.
        // A raw child.top passed as an offset would apply the floating header inset twice.
        private val manager by lazy { type.getMethod("getLayoutManager") }
        private val adapter by lazy { type.getMethod("getAdapter") }
        private val snapshot by lazy { manager.returnType.getMethod("onSaveInstanceState") }
        private val restore by lazy { manager.returnType.getMethod("onRestoreInstanceState", Parcelable::class.java) }

        private fun save(view: View): (() -> Boolean)? {
            val layout = manager.invoke(view) ?: return null
            val data = adapter.invoke(view) ?: return null
            val state = snapshot.invoke(layout) as? Parcelable ?: return null
            val apply = restore
            return {
                val same = manager.invoke(view) === layout && adapter.invoke(view) === data
                if (same) {
                    apply.invoke(layout, state)
                    view.requestLayout()
                }
                same
            }
        }

        fun target(view: View) = BackToTopScroll(view,
            currentDepth = { pixels.invoke(view) as Int },
            stop = { halt.invoke(view) },
            offset = {
                val remaining = pixels.invoke(view) as Int
                // For a distant destination, skip the expensive middle before easing to rest.
                if (remaining > view.height * 5) {
                    position.invoke(view, 1)
                    view.height * 2
                } else remaining.takeIf { it > 0 } ?: view.height
            },
            finish = { position.invoke(view, 0) },
            save = { save(view) })
    }

    class Lazy(type: Class<*>) {
        private val info = type.getMethod("getLayoutInfo")
        private val orientation = info.returnType.getMethod("getOrientation")
        private val reverse = info.returnType.getMethod("getReverseLayout")
        private val backwards = type.getMethod("getCanScrollBackward")
        private val index = type.getMethod("getFirstVisibleItemIndex")
        private val pixels = type.getMethod("getFirstVisibleItemScrollOffset")
        private val delta = type.getMethod("dispatchRawDelta", java.lang.Float.TYPE)
        private val jump = type.getMethod("requestScrollToItem", Integer.TYPE, Integer.TYPE)

        fun target(view: View, state: Any): BackToTopScroll? {
            val layout = info.invoke(state) ?: return null
            if ((orientation.invoke(layout) as? Enum<*>)?.name != "Vertical" || reverse.invoke(layout) != false) return null
            return BackToTopScroll(view, state, atStart = { backwards.invoke(state) == false },
                currentDepth = { if (index.invoke(state) == 0) pixels.invoke(state) as Int else view.height },
                offset = {
                    val first = index.invoke(state) as Int
                    if (first > 8) jump.invoke(state, 1, 0)
                    if (first == 0) pixels.invoke(state) as Int else view.height * 2
                },
                step = { delta.invoke(state, -it.toFloat()) },
                finish = { jump.invoke(state, 0, 0) },
                save = {
                    val first = index.invoke(state) as Int
                    val offset = pixels.invoke(state) as Int
                    val restore = {
                        jump.invoke(state, first, offset)
                        true
                    }
                    restore
                })
        }
    }

    companion object {
        fun list(view: AbsListView) = BackToTopScroll(view,
            currentDepth = {
                if (view.firstVisiblePosition == 0) view.paddingTop - (view.getChildAt(0)?.top ?: view.paddingTop)
                else view.height * 2
            },
            step = { view.scrollListBy(-it) }, stop = { view.fling(0) }, finish = { view.setSelection(0) },
            save = {
                val adapter = view.adapter
                val index = view.firstVisiblePosition
                val offset = (view.getChildAt(0)?.top ?: view.paddingTop) - view.paddingTop
                val restore = {
                    val valid = view.adapter === adapter && index in 0 until view.count
                    if (valid) view.setSelectionFromTop(index, offset)
                    valid
                }
                restore
            })

        /** Only expand an app bar in the same coordinator as the list. */
        fun expandHeader(view: View) {
            appBar(view)?.let { setExpanded(it, true, true) }
        }

        private fun setExpanded(bar: View, expanded: Boolean, animate: Boolean) {
            bar.javaClass.getMethod("setExpanded", java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)
                .invoke(bar, expanded, animate)
        }

        private fun appBar(view: View): View? {
            val loader = view.context.classLoader
            val coordinator = loader.loadClass("androidx.coordinatorlayout.widget.CoordinatorLayout")
            val appBar = loader.loadClass("com.google.android.material.appbar.AppBarLayout")
            var parent = view.parent as? ViewGroup
            while (parent != null) {
                if (coordinator.isInstance(parent)) {
                    val group = parent
                    val bar = (0 until group.childCount).map { group.getChildAt(it) }.singleOrNull {
                        it.isShown && it.height > 0 && appBar.isInstance(it)
                    }
                    if (bar != null) return bar
                }
                parent = parent.parent as? ViewGroup
            }
            return null
        }
    }
}
