// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import androidx.core.view.WindowInsetsCompat
import java.lang.reflect.Proxy
import kotlin.math.abs

internal class ComposeHostRuntime(private val loader: ClassLoader) {
    fun type(name: String): Class<*> = Class.forName(name, false, loader)
    val modifier = type("androidx.compose.ui.Modifier")
    val composer = type("androidx.compose.runtime.Composer")
    private val create = type("androidx.compose.runtime.SnapshotStateKt").getMethod("mutableStateOf\$default",
        Any::class.java, type("androidx.compose.runtime.SnapshotMutationPolicy"), Int::class.javaPrimitiveType, Any::class.java)
    private val read = type("androidx.compose.runtime.State").getMethod("getValue")
    private val write = type("androidx.compose.runtime.MutableState").getMethod("setValue", Any::class.java)
    private val localView by lazy {
        type("androidx.compose.ui.platform.AndroidCompositionLocals_androidKt").getMethod("getLocalView").invoke(null)
    }
    private val consume by lazy { composer.getMethod("consume", type("androidx.compose.runtime.CompositionLocal")) }

    fun local(owner: Any?, key: Any?): Any? {
        if (owner == null || key == null) return null
        return consume.invoke(owner, key)
    }

    fun view(owner: Any?): View? = local(owner, localView) as? View

    inner class FloatState {
        private val handle = create.invoke(null, 0f, null, 2, null)
        private var last = 0f

        fun read(): Float = (read.invoke(handle) as Number).toFloat()

        fun update(value: Float, tolerance: Float = .0001f) {
            if (abs(value - last) < tolerance) return
            write.invoke(handle, value)
            last = value
        }
    }
}

internal class ComposeRenderScope<T : Any> {
    private class Frame<T>(var value: T? = null)
    private val frames = ThreadLocal<java.util.ArrayDeque<Frame<T>>>()

    fun current(): T? = frames.get()?.peek()?.value

    fun around(bind: (MethodHook.MethodHookParam) -> T?): MethodHook = object : MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val stack = frames.get() ?: java.util.ArrayDeque<Frame<T>>().also(frames::set)
            val frame = Frame<T>()
            stack.push(frame)
            frame.value = bind(p)
        }

        override fun afterHookedMethod(p: MethodHookParam) {
            val stack = frames.get() ?: return
            stack.poll()
            if (stack.isEmpty()) frames.remove()
        }
    }
}

internal fun hostCallback(interfaceType: Class<*>, label: String, callback: (String, Array<out Any?>) -> Any?): Any {
    return Proxy.newProxyInstance(interfaceType.classLoader, arrayOf(interfaceType)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.getOrNull(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> label
            else -> callback(method.name, args ?: emptyArray())
        }
    }
}

internal fun Activity.acceptsPortraitInsets(allowFinishing: Boolean = false): Boolean {
    return (allowFinishing || !isFinishing) && !isDestroyed && !isInMultiWindowMode && !isInPictureInPictureMode &&
        resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
}

internal fun Activity.hasKeyboardInsets(): Boolean {
    val decor = window.decorView
    return decor.rootWindowInsets?.let { decor.keyboardIsVisible(it) } ?: false
}

internal fun View.keyboardIsVisible(insets: WindowInsets): Boolean {
    if (Build.VERSION.SDK_INT >= 30) return insets.isVisible(WindowInsets.Type.ime())
    return WindowInsetsCompat.toWindowInsetsCompat(insets, this).isVisible(WindowInsetsCompat.Type.ime())
}

internal fun View.containsScreenPoint(event: MotionEvent): Boolean {
    val clip = Rect()
    if (!getLocalVisibleRect(clip)) return false
    val screen = IntArray(2).also(::getLocationOnScreen)
    val x = event.rawX - screen[0]
    val y = event.rawY - screen[1]
    return x >= clip.left && x < clip.right && y >= clip.top && y < clip.bottom
}

internal class TouchedListScroll(private val touchSlop: Int) {
    private data class Contact(val id: Int, val x: Float, val y: Float)
    private enum class Axis { Waiting, Vertical, Horizontal }

    private val scroll = DetailBarScroll()
    private var origin: Contact? = null
    private var axis = Axis.Waiting

    fun begin(event: MotionEvent, surface: View) {
        origin = Contact(event.getPointerId(0), event.x, event.y)
        axis = Axis.Waiting
        scroll.bind(surface)
        scroll.touch(SystemClock.uptimeMillis())
    }

    fun update(event: MotionEvent) {
        val start = origin ?: return
        val index = event.findPointerIndex(start.id)
        if (index < 0 || (event.actionMasked == MotionEvent.ACTION_POINTER_UP && index == event.actionIndex)) {
            origin = null
            axis = Axis.Horizontal
            return
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) origin = null
        if (event.actionMasked != MotionEvent.ACTION_MOVE || axis == Axis.Horizontal) return
        if (axis == Axis.Waiting) {
            val dx = abs(event.getX(index) - start.x)
            val dy = abs(event.getY(index) - start.y)
            if (maxOf(dx, dy) < touchSlop) return
            axis = if (dy > dx) Axis.Vertical else Axis.Horizontal
        }
        if (axis == Axis.Vertical) scroll.touch(SystemClock.uptimeMillis())
    }

    fun consumeListDelta(consumed: Float, height: Int, atTop: () -> Boolean): Float? {
        if (axis != Axis.Vertical) return null
        // Compose reports consumed distance in the opposite direction to View scrolling.
        return scroll.consume(-consumed, height, SystemClock.uptimeMillis(), atTop)
    }

    fun reset() {
        origin = null
        axis = Axis.Waiting
        scroll.bind(null)
    }
}

internal abstract class HookActivityLifecycle : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
