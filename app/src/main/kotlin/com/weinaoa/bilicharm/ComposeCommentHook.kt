// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import java.util.function.Supplier

internal class ComposeCommentHook(private val settings: Supplier<Config>) {
    companion object {
        @Volatile var installed = false
            private set
    }

    fun install(application: Application, dex: HostDex): Boolean {
        val entry = dex.optionalMethod("comment input bar") {
            searchPackages("kntr.common.comment.page.ui")
            matcher { usingStrings("kntr.common.comment.page.ui.CommentInputBar ("); returnType("void") }
        } ?: return false
        val loader = application.classLoader
        val host = ComposeHostRuntime(loader)
        val sessions = ComposeDockSessions(host, settings, setOf(UNITED_VIDEO, UNITED_PLAYLIST, COMPOSE_VERTEX))
        val lists = ComposeLazyListBinding(host, dex)
        val motion = ComposeBarMotion(dex)
        val viewport = CommentViewport(dex)
        val int = Int::class.javaPrimitiveType
        val inset = host.type("androidx.compose.foundation.layout.WindowInsets")
        val createInsets = host.type("androidx.compose.foundation.layout.WindowInsetsKt").getMethod("WindowInsets", int, int, int, int)
        val render = entry.getMethodInstance(loader)
        val args = render.parameterTypes
        val insetSlot = args.size - 3
        require(args.size in 9..10 && args[0] == String::class.java && args[2] == Boolean::class.javaPrimitiveType &&
            args[3].name == "kotlin.jvm.functions.Function1" && args[4] == host.modifier &&
            args[5].name == "kotlin.jvm.functions.Function0" && (insetSlot == 6 || args[6] == Boolean::class.javaPrimitiveType) &&
            args[insetSlot] == inset && args[insetSlot + 1] == host.composer && args.last() == int)

        HookRuntime.hookMethod(render, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val call = CommentInvocation(p.args, insetSlot)
                val page = sessions.current ?: return
                val composition = host.view(call.composer) ?: return
                if (composition.rootView !== page.window) return

                page.bindDock(composition)
                val collapse = page.renderFraction()
                val editing = page.keyboard
                val managesOwnEditor = page.activity.javaClass.name == COMPOSE_VERTEX
                if (!page.eligible || (editing && managesOwnEditor)) return
                val reserve = page.inset
                if (page.hideOnScroll) {
                    val visibility = if (editing) 0f else collapse
                    val localLayout = motion.apply(call.modifier, visibility, reserve, measured = page::measured)
                    call.assign(4, localLayout)
                }
                if (page.immersive) {
                    val edges = createInsets.invoke(null, 0, 0, 0, reserve)
                    call.assign(insetSlot, edges)
                }
            }
        })
        HookRuntime.hookMethod(viewport.update, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val session = sessions.current ?: return
                val view = p.thisObject as ViewGroup
                if (view.rootView !== session.window) return
                session.viewport = view
                if (session.immersive && session.eligible && viewport.fill(view, session.window.height)) p.setResult(null)
            }
        })
        lists.track(sessions)
        sessions.install(application) { session, event ->
            session.touch(event, surfaceAtDown = {
                val activity = session.activity
                val id = activity.resources.externalIdentifier("comment_container", "id", activity.packageName)
                session.window.findViewById<View>(id)
                    ?: if (activity.javaClass.name == COMPOSE_VERTEX) session.attachedDock() else null
            })
        }
        installed = true
        return true
    }

    private class CommentInvocation(private val arguments: Array<Any?>, private val insetSlot: Int) {
        val composer get() = arguments[insetSlot + 1]
        val modifier get() = arguments[4]

        fun assign(slot: Int, value: Any?) {
            arguments[slot] = value
            val dirtyWord = arguments.lastIndex
            arguments[dirtyWord] = (arguments[dirtyWord] as Int) and (0b011 shl (1 + slot * 3)).inv()
        }
    }

    private class CommentViewport(dex: HostDex) {
        private val layout = dex.method("comment viewport layout") {
            searchPackages("com.bilibili.ship.theseus.united.page.comment")
            matcher { paramTypes(); returnType("void"); usingStrings("invalid zero visible height") }
        }
        val update = layout.getMethodInstance(dex.loader)
        private val owner = update.declaringClass
        private val writes = layout.usingFields.filter { it.usingType.isWrite() && it.field.className == owner.name }
            .map { it.field.getFieldInstance(dex.loader).apply { isAccessible = true } }.distinct()
        private val child = owner.declaredFields.single { it.type.declaringClass == owner &&
            ViewGroup::class.java.isAssignableFrom(it.type) }.apply { isAccessible = true }
        private val clip = child.type
        private val sizes = writes.filter { it.type == Int::class.javaPrimitiveType }.also { require(it.size == 3) }
        private val top = sizes[0]
        private val width = sizes[1]
        private val height = sizes[2]
        private val dirty = writes.single { it.type == Boolean::class.javaPrimitiveType }
        private val occlusion = writes.single { it.type == Int::class.javaObjectType }
        private val clipHeight = clip.declaredFields.single { it.type == Int::class.javaPrimitiveType &&
            !java.lang.reflect.Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }

        private fun exactSize(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

        fun fill(container: ViewGroup, windowHeight: Int): Boolean {
            val layer = child.get(container) as? ViewGroup ?: return false
            if (!clip.isInstance(layer)) return false
            val location = IntArray(2).also(container::getLocationInWindow)
            val box = Rect(container.paddingLeft, container.paddingTop,
                container.width - container.paddingRight, container.height - container.paddingBottom)
            box.bottom = minOf(box.bottom, windowHeight - location[1])
            if (box.isEmpty) return false

            val viewportWidth = box.width()
            val viewportHeight = box.height()
            val refresh = dirty.getBoolean(container) || clipHeight.getInt(layer) != viewportHeight ||
                layer.isLayoutRequested || layer.measuredWidth != viewportWidth || layer.measuredHeight != viewportHeight

            // These fields form the host viewport cache read by later Compose layout passes.
            top.setInt(container, location[1] + box.top)
            width.setInt(container, viewportWidth)
            height.setInt(container, viewportHeight)
            clipHeight.setInt(layer, viewportHeight)
            occlusion.set(container, null)
            if (refresh) {
                layer.getChildAt(0)?.forceLayout()
                layer.forceLayout()
                layer.measure(exactSize(viewportWidth), exactSize(viewportHeight))
            }
            if (refresh || layer.left != box.left || layer.top != box.top ||
                layer.right != box.right || layer.bottom != box.bottom) {
                layer.layout(box.left, box.top, box.right, box.bottom)
            }
            if (refresh) dirty.setBoolean(container, false)
            return true
        }
    }
}
