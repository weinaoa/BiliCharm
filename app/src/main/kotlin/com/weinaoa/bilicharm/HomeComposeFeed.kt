// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Field
import java.util.WeakHashMap
import org.luckypray.dexkit.query.enums.StringMatchType

/** Only full viewport lazy content in registered home pager windows may claim the inset. */
internal object HomeComposeFeed {
    private val hosts = WeakHashMap<View, Inset>()
    private val measuring = ThreadLocal<Inset?>()
    private var available = false

    class Inset(val view: ViewGroup, val owner: View, val depth: Int) {
        var policy: Any? = null
        var field: Field? = null
        var original: Any? = null
        var replacement: Any? = null
        var offset: (() -> Int)? = null
        var failed = false
        fun extend() {
            if (policy == null) return
            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
            if (lp.topMargin == 0) {
                lp.topMargin = -depth
                view.layoutParams = lp
            }
        }
        fun start(): Int = runCatching { -(offset?.invoke() ?: 0) }.onFailure {
            failed = true
            HookRuntime.log("HOME_COMPOSE_SCROLL_UNAVAILABLE: $it")
        }.getOrDefault(depth)
        fun release() {
            hosts.remove(owner)
            field?.let { if (it.get(policy) === replacement) it.set(policy, original) }
            val lp = view.layoutParams as ViewGroup.MarginLayoutParams
            if (lp.topMargin == -depth) {
                lp.topMargin = 0
                view.layoutParams = lp
            }
        }
    }

    fun bind(view: ViewGroup, depth: Int): Inset? {
        if (!available || view.childCount != 1) return null
        val owner = view.getChildAt(0)
        if (owner.javaClass.name != "androidx.compose.ui.platform.AndroidComposeView") return null
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return null
        if (lp.topMargin != 0 || lp.height != ViewGroup.LayoutParams.MATCH_PARENT) return null
        val inset = Inset(view, owner, depth)
        hosts[owner] = inset
        owner.forceLayout()
        view.requestLayout()
        return inset
    }

    fun install(dex: HostDex) {
        val host = ComposeHostRuntime(dex.loader)
        val owner = host.type("androidx.compose.ui.platform.AndroidComposeView")
        val constraints = host.type("androidx.compose.ui.unit.Constraints")
        val width = constraints.getMethod("getMaxWidth-impl", java.lang.Long.TYPE)
        val height = constraints.getMethod("getMaxHeight-impl", java.lang.Long.TYPE)
        val padding = host.type("androidx.compose.foundation.layout.PaddingValues")
        val methods = padding.methods.associateBy { it.name }
        val top = methods.keys.single { it.startsWith("calculateTopPadding") }
        // A nested Compose owner must not inherit another page's measurement scope.
        val stack = ThreadLocal<java.util.ArrayList<Inset?>>()
        val scope = object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (hosts.isEmpty()) return
                val current = measuring.get()
                val next = hosts[param.thisObject as? View ?: return]
                if (next == null && current == null && stack.get() == null) return
                val frames = stack.get() ?: java.util.ArrayList<Inset?>().also(stack::set)
                frames.add(current)
                measuring.set(next)
            }
            override fun afterHookedMethod(param: MethodHookParam) {
                val frames = stack.get() ?: return
                val previous = frames.removeAt(frames.lastIndex)
                if (frames.isEmpty()) stack.remove()
                if (previous == null) measuring.remove() else measuring.set(previous)
            }
        }
        owner.declaredMethods.filter { it.name in setOf("onMeasure", "onLayout", "dispatchDraw") }
            .forEach { HookRuntime.hookMethod(it, scope) }
        for ((kind, stateName) in listOf("list" to "LazyListState", "grid" to "grid.LazyGridState")) {
            runCatching {
                val state = host.type("androidx.compose.foundation.lazy.$stateName")
                val method = dex.method("home lazy $kind measure") {
                    searchPackages("androidx.compose.foundation.lazy")
                    matcher {
                        returnType("androidx.compose.ui.layout.MeasureResult")
                        paramCount(2)
                        usingStrings("null verticalArrangement when isVertical == true",
                            if (kind == "grid") "negative beforeContentPadding" else "invalid beforeContentPadding")
                        addInvoke {
                            declaredClass(padding)
                            name("calculateTopPadding", StringMatchType.StartsWith)
                        }
                    }
                }.getMethodInstance(dex.loader)
                check(method.parameterTypes.last() == java.lang.Long.TYPE)
                val fields = method.declaringClass.declaredFields
                val pad = fields.single { it.type == padding }.apply { isAccessible = true }
                val scroll = fields.single { it.type == state }.apply { isAccessible = true }
                val index = state.getMethod("getFirstVisibleItemIndex")
                val offset = state.getMethod("getFirstVisibleItemScrollOffset")
                HookRuntime.hookMethod(method, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val inset = measuring.get() ?: return
                        if (inset.failed || inset.policy === param.thisObject) return
                        runCatching {
                            val bounds = param.args[1]
                            val w = width.invoke(null, bounds) as Int
                            val h = height.invoke(null, bounds) as Int
                            val parent = inset.view.parent as? View ?: return
                            if (parent.height <= inset.depth || w != parent.width || h !in parent.height..(parent.height + inset.depth)) return
                            val target = param.thisObject ?: return
                            val native = pad.get(target) ?: return
                            val list = scroll.get(target) ?: return
                            val dp = inset.depth / parent.resources.displayMetrics.density
                            val proxy = hostCallback(padding, "BiliCharm home feed padding") { name, args ->
                                val v = methods.getValue(name).invoke(native, *args)
                                if (name == top) (v as Float) + dp else v
                            }
                            inset.field?.let { if (it.get(inset.policy) === inset.replacement) it.set(inset.policy, inset.original) }
                            pad.set(target, proxy)
                            inset.field = pad
                            inset.original = native
                            inset.replacement = proxy
                            inset.policy = target
                            inset.offset = { if (index.invoke(list) as Int > 0) inset.depth else offset.invoke(list) as Int }
                        }.onFailure {
                            inset.failed = true
                            HookRuntime.log("HOME_COMPOSE_MEASURE_FAILED: $it")
                        }
                    }
                })
                available = true
            }.onFailure { HookRuntime.log("HOME_COMPOSE_${kind}_UNSUPPORTED: $it") }
        }
    }
}
