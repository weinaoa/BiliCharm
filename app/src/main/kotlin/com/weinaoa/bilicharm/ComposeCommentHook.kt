// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import java.util.function.Supplier

internal class ComposeCommentHook(private val settings: Supplier<Config>) {
    companion object {
        private val replyPages = java.util.WeakHashMap<android.app.Activity, java.lang.ref.WeakReference<View>>()
        fun ownsReply(activity: android.app.Activity): Boolean =
            replyPages[activity]?.get()?.isAttachedToWindow == true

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
        val subject = ComposeRenderScope<Boolean>()
        val reply = if (android.os.Build.VERSION.SDK_INT >= 33) runCatching {
            val parent = entry.callers.distinctBy { it.descriptor }.single {
                it.usingStrings.any { text -> text.startsWith("kntr.common.comment.page.ui.CommentPageInputBar (") }
            }
            require(parent.className.startsWith("kntr.common.comment.page.ui."))
            require(entry.invokes.any { it.name.startsWith("getEmoji_circle_line") &&
                it.className == "com.bilibili.compose.iconfont.BiliIconfont" })
            val alpha = host.type("androidx.compose.ui.draw.AlphaKt")
                .getMethod("alpha", host.modifier, Float::class.javaPrimitiveType)
            val invoke = host.type("kotlin.jvm.functions.Function1").getMethod("invoke", Any::class.java)
            // An absent subject can produce the same hint as a closed comment
            // section. Check the same backing data as the host, not its localized label.
            runCatching {
                val model = "kntr.common.comment.common.model.SubjectDescription"
                val config = parent.invokes.distinctBy { it.descriptor }.single {
                    it.className == parent.paramTypeNames.first() && it.paramCount == 0 &&
                        it.returnTypeName == model + "\$InputConfig"
                }
                val reader = parent.invokes.distinctBy { it.descriptor }.single {
                    it.returnTypeName == model && it.paramCount == 0 &&
                        config.invokes.any { call -> call.descriptor == it.descriptor }
                }
                val data = parent.usingFields.filter { it.usingType.isRead() }.map { it.field }
                    .distinctBy { it.descriptor }.single {
                        it.className == config.className && it.typeName == reader.className
                    }.getFieldInstance(loader).apply { isAccessible = true }
                val read = reader.getMethodInstance(loader).apply { isAccessible = true }
                HookRuntime.hookMethod(parent.getMethodInstance(loader), subject.around { param ->
                    if (!settings.get().b("DYNAMIC_GLASS_BOTTOM_BAR")) return@around null
                    val source = data.get(param.args[0]) ?: return@around null
                    read.invoke(source) != null
                })
            }.onFailure { HookRuntime.log("COMMENT_SUBJECT_UNAVAILABLE $it") }
            alpha to invoke
        }.onFailure { HookRuntime.log("COMMENT_DOCK_UNAVAILABLE $it") }.getOrNull() else null
        val docks = java.util.WeakHashMap<ComposeDockSession, ComposeOpusFloatingDock>()
        val sessions = ComposeDockSessions(host, settings, setOf(UNITED_VIDEO, UNITED_PLAYLIST, COMPOSE_VERTEX),
            synchronizeDock = { page ->
                if (android.os.Build.VERSION.SDK_INT >= 33) docks[page]?.let { dock ->
                    runCatching { dock.synchronize() }.onFailure {
                        dock.release()
                        HookRuntime.log("COMMENT_DOCK_BYPASS $it")
                    }
                }
            },
            pauseDock = { page ->
                if (android.os.Build.VERSION.SDK_INT >= 33) docks[page]?.pause()
                if (page !in docks) page.pause()
            },
            releaseDock = { page ->
                replyPages.remove(page.activity)
                if (android.os.Build.VERSION.SDK_INT >= 33) docks.remove(page)?.release()
            },
            onCollapse = { page, value ->
                if (android.os.Build.VERSION.SDK_INT >= 33) docks[page]?.move(value)
            })
        val lists = ComposeLazyListBinding(host, dex)
        // Only remove the native slot once this reply list can reserve its own tail.
        val extended = java.util.WeakHashMap<ComposeDockSession, View>()
        if (android.os.Build.VERSION.SDK_INT >= 33 && reply != null) runCatching {
            check(installScrollTail(host, dex, sessions, lists, HostPaddingValues(host)) { page ->
                if (page.activity.javaClass.name != COMPOSE_VERTEX || !settings.get().b("DYNAMIC_GLASS_BOTTOM_BAR"))
                    return@installScrollTail null
                val dock = docks[page]?.takeIf { it.replacesNative } ?: return@installScrollTail null
                if (extended.put(page, dock.source) !== dock.source) dock.source.post { page.invalidateLayout() }
                dock.minimumHeight
            })
        }.onFailure { HookRuntime.log("COMMENT_SCROLL_TAIL_UNAVAILABLE: $it") }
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
                if (!page.eligible) return
                if (managesOwnEditor) replyPages[page.activity] = java.lang.ref.WeakReference(composition)
                val reserve = page.inset
                if (android.os.Build.VERSION.SDK_INT >= 33 && managesOwnEditor && reply != null &&
                    settings.get().b("DYNAMIC_GLASS_BOTTOM_BAR") && p.args[2] == true && p.args[3] != null) {
                    val dock = docks[page]?.takeIf { it.source === composition && it.replacesNative }
                        ?: ComposeOpusFloatingDock(page, composition, settings::get, reply = true) {}.also {
                            docks.put(page, it)?.release()
                            composition.post { sessions.refreshDock(page); page.invalidateLayout() }
                        }
                    dock.bindReply(p.args[0] as? String ?: "", p.args[3]!!, reply.second, subject.current())
                    val hidden = reply.first.invoke(null, call.modifier, 0f)
                    val extend = extended[page] === composition && !editing
                    val fraction = if (extend) 1f else if (page.hideOnScroll) collapse else 0f
                    call.assign(4, motion.apply(hidden, fraction,
                        if (extend) 0 else reserve, dock.minimumHeight, page::measured))
                    call.assign(insetSlot, createInsets.invoke(null, 0, 0, 0, reserve))
                    return
                }
                if (android.os.Build.VERSION.SDK_INT >= 33) docks.remove(page)?.release()
                if (editing && managesOwnEditor) return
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
