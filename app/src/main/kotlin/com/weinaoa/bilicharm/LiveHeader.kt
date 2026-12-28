// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import com.weinaoa.bilicharm.LiveComponent.*
import java.util.WeakHashMap

/** A single LynxView can also contain Back, Follow and Settings. Only mask verified subtrees. */
internal class LiveHeader {
    private data class State(val alpha: Float, val pointer: Int, val accessibility: Int?, var pass: Int)
    private val states = WeakHashMap<Any, State>()
    private val names = LiveAnchorName()
    private var pass = 0
    private val angles = LiveMultiview()
    private var failed = false
    private var api: Access? = null

    internal class Access(val binding: LynxRankBindings, loader: ClassLoader) {
        private val base = loader.loadClass("com.lynx.tasm.behavior.ui.LynxBaseUI")
        val root = loader.loadClass("com.lynx.tasm.LynxView").getMethod("getLynxUIRoot")
        private val children = base.getMethod("getChildren")
        val alpha = base.getMethod("getAlpha")
        val setAlpha = base.getMethod("setAlpha", Float::class.javaPrimitiveType)
        val setPointer = base.getMethod("setPointerEvents", Int::class.javaPrimitiveType)
        private val events = base.getMethod("pointerEvents").returnType
        private val pointer = base.declaredFields.single { it.type == events && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .apply { isAccessible = true }
        val none = events.enumConstants!!.filterIsInstance<Enum<*>>().single { it.name == "None" }.ordinal
        fun pointer(node: Any) = (pointer.get(node) as Enum<*>).ordinal
        fun children(node: Any) = (children.invoke(node) as List<*>).filterNotNull()
    }

    fun apply(config: Config, top: View?, ranks: View?, cards: View?, player: View?, fullscreen: Boolean = false) {
        val binding = LiveMedalRankRow.lynxBindings ?: return
        if (failed) return
        try {
            val access = api ?: Access(binding, (top ?: ranks ?: cards ?: return).context.classLoader).also { api = it }

            fun scan(container: View?, row: Int) {
                if (container !is ViewGroup || !container.isShown) return
                val parent = if (container.childCount == 1 &&
                    !access.root.declaringClass.isInstance(container.getChildAt(0)))
                    container.getChildAt(0) as? ViewGroup ?: return else container
                val view = (0 until parent.childCount).map { parent.getChildAt(it) }
                    .singleOrNull { access.root.declaringClass.isInstance(it) } ?: return
                val root = access.root.invoke(view) ?: return
                val nodes = access.children(root)
                fun visit(node: Any) {
                    val option = LiveComponent.header(row, binding.label(node))
                    if (option != null) {
                        if (!option.hidden(config)) return
                        mask(access, node)
                        if (option == AUDIENCE) {
                            // Avatars and the count are siblings of the flattened rank background.
                            val box = binding.bounds(node)
                            if (box.left >= view.width / 2 && box.right <= view.width) {
                                for (sibling in nodes) {
                                    if (sibling !== node && binding.label(sibling).isNullOrEmpty() &&
                                        box.contains(binding.bounds(sibling))) mask(access, sibling)
                                }
                            }
                        }
                        option.applied()
                    } else if (row != 1) access.children(node).forEach(::visit)
                }
                nodes.forEach(::visit)
                if (fullscreen && row == 2 && (HOT.hidden(config) || POPULAR.hidden(config)))
                    angles.apply(access, view, nodes, config, pass)
                if (row == 1 && player != null && (FANS.hidden(config) || VOYAGE.hidden(config)))
                    names.apply(access, nodes, player, config, view.width, pass)
            }
            if (FANS.hidden(config) || VOYAGE.hidden(config) || AUDIENCE.hidden(config)) scan(top, 1)
            if (HOT.hidden(config) || POPULAR.hidden(config) || MORE.hidden(config) || COMPANION.hidden(config)) scan(ranks, 2)
            if (PLANET.hidden(config) || WISHLIST.hidden(config) || BANNER.hidden(config)) scan(cards, 3)

        } catch (error: Exception) {
            failed = true
            restore()
            HookRuntime.log("LIVE_HEADER_UNSUPPORTED: ${error.javaClass.simpleName}")
        }
    }

    private fun mask(a: Access, node: Any) {
        val view = a.binding.nativeView(node)
        val alpha = a.alpha.invoke(node) as Float
        val pointer = a.pointer(node)
        states.getOrPut(node) { State(alpha, pointer, view?.importantForAccessibility, pass) }.pass = pass
        if (pointer != a.none) a.setPointer.invoke(node, a.none)
        if (alpha != 0f) a.setAlpha.invoke(node, 0f)
        if (view != null && view.importantForAccessibility != View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        // Flattened descendants are drawn independently by their nearest native parent.
        if (view == null) a.children(node).forEach { mask(a, it) }
    }

    private fun release(a: Access, all: Boolean) {
        names.release(if (all) null else pass)
        angles.release(a, if (all) null else pass)
        val iterator = states.entries.iterator()
        while (iterator.hasNext()) {
            val (node, state) = iterator.next()
            if (!all && state.pass == pass) continue
            iterator.remove()
            runCatching {
                if (a.pointer(node) == a.none) a.setPointer.invoke(node, state.pointer)
                if (a.alpha.invoke(node) == 0f) a.setAlpha.invoke(node, state.alpha)
                state.accessibility?.let { a.binding.nativeView(node)?.importantForAccessibility = it }
            }.onFailure { HookRuntime.log("LIVE_HEADER_RESTORE_FAILED: ${it.javaClass.simpleName}") }
        }
    }

    fun beginLayout() { pass++ }
    fun endLayout() { api?.let { release(it, false) } }
    fun restore() { api?.let { release(it, true) } }
}
