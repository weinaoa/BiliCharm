// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import java.util.WeakHashMap

/** Chronos also renders non-player widgets. Only bind the overlay in a known player subtree. */
internal class DanmakuFpsHook private constructor(
    private val chronos: Class<*>, private val rate: Float
) {
    private val valid = chronos.getMethod("isValid")
    private val read = chronos.getMethod("getMaximumFrameRate")
    private val write = chronos.getMethod("setMaximumFrameRate", Float::class.javaPrimitiveType)
    private val bound = WeakHashMap<View, Boolean>()

    companion object {
        const val QUERY = "Chronos player overlay attach"

        fun install(dex: HostDex, rate: Float) {
            val attach = dex.method(QUERY) {
                matcher {
                    declaredClass("com.bilibili.cron.ChronosView")
                    name("onAttachedToWindow")
                    paramCount(0)
                    returnType("void")
                }
            }.getMethodInstance(dex.loader)
            val hook = DanmakuFpsHook(attach.declaringClass, rate)
            require(ViewGroup::class.java.isAssignableFrom(hook.chronos) &&
                hook.valid.returnType == Boolean::class.javaPrimitiveType &&
                hook.read.returnType == Float::class.javaPrimitiveType && hook.write.returnType == Void.TYPE)
            HookRuntime.hookMethod(attach, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!param.hasThrowable()) hook.bind(param.thisObject as ViewGroup)
                }
            })
            StartupActivities.onAlreadyResumed { activity ->
                hook.tree(activity.window.decorView).filter { hook.chronos.isInstance(it) }
                    .forEach { hook.bind(it as ViewGroup) }
            }
        }
    }

    private fun tree(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) yieldAll(tree(root.getChildAt(i)))
    }

    private fun bind(view: ViewGroup) {
        if (!view.isAttachedToWindow || bound.containsKey(view)) return
        val parents = generateSequence(view.parent as? ViewGroup) { it.parent as? ViewGroup }
        fun ancestor(name: String): ViewGroup? {
            val id = view.resources.externalIdentifier(name, "id", view.context.packageName)
            return if (id > 0) parents.firstOrNull { it.id == id } else null
        }
        val live = ancestor("chronos_danmaku_view_container") != null
        val player = ancestor(if (live) "room_root_layout" else "video_container")
        if (player == null || parents.any { it.javaClass.name.endsWith(".ChronosWidgetView") }) return
        val probe = if (live) FeatureProbe.LIVE_FPS else FeatureProbe.VIDEO_FPS
        bound[view] = true
        val binding = Binding(view, probe)
        view.addOnAttachStateChangeListener(binding)
        view.post(binding)
    }

    private inner class Binding(
        val view: ViewGroup, val probe: FeatureProbe
    ) : Runnable, View.OnAttachStateChangeListener {
        private var original: Float? = null

        override fun run() {
            if (!view.isAttachedToWindow) return
            runCatching {
                if (valid.invoke(view) != true) return
                original = read.invoke(view) as Float
                write.invoke(view, rate)
                check(read.invoke(view) == rate) { "Unexpected Chronos frame rate" }
                probe.applied()
                HookRuntime.log("PLAYER_DANMAKU_FPS_APPLIED $probe target=$rate")
            }.onFailure {
                probe.failed("弹幕帧率设置失败")
                HookRuntime.log("DANMAKU_FPS_UNSUPPORTED $probe $it")
            }
        }

        override fun onViewAttachedToWindow(v: View) = Unit

        override fun onViewDetachedFromWindow(v: View) {
            view.removeCallbacks(this)
            view.removeOnAttachStateChangeListener(this)
            bound.remove(view)
            val previous = original ?: return
            runCatching {
                // A pooled overlay can be reused. Do not undo a later host change.
                if (valid.invoke(view) == true && read.invoke(view) == rate) write.invoke(view, previous)
            }.onFailure { HookRuntime.log("PLAYER_DANMAKU_FPS_RESTORE $it") }
        }
    }
}
