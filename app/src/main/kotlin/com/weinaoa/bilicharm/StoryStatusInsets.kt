// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import android.widget.ImageView
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.function.Supplier

internal const val STORY_ACTIVITY = "com.bilibili.video.story.StoryVideoActivity"

internal fun Context.activityOwner(): Activity? {
    val seen = IdentityHashMap<Context, Unit>()
    var cursor: Context? = this
    while (cursor != null && seen.put(cursor, Unit) == null) {
        if (cursor is Activity) return cursor
        cursor = (cursor as? ContextWrapper)?.baseContext
    }
    return null
}

internal class StoryStatusInsets(private val settings: Supplier<Config>) {
    private data class Redraw(val inset: StoryPlayerCompat.TopInset, val args: Array<Any?>)

    private val delayedByWindow = WeakHashMap<Activity, WeakHashMap<Any, Redraw>>()

    fun install(dex: HostDex) {
        runCatching {
            val method = dex.method("story viewport") {
                searchPackages("com.bilibili.video.story.player")
                matcher {
                    returnType("void")
                    if (dex.known895) paramTypes("int", "int", "int", "int", "int") else paramTypes("int", "int")
                    usingStrings("setViewportInfo", "StoryPlayer")
                }
            }.getMethodInstance(dex.loader)
            val binding = StoryPlayerCompat.resolve(method, Context::class.java)
            // The placeholder is laid out independently before the player renders its first frame.
            val cover = dex.method("story vertical cover") {
                searchPackages("com.bilibili.video.story")
                matcher {
                    returnType("void")
                    paramCount(1)
                    usingStrings("storyVerticalViewHolder setCover")
                }
            }.invokes.distinctBy { it.descriptor }.single {
                it.className.startsWith("com.bilibili.video.story.view.") &&
                    it.paramTypeNames == listOf("int") && it.returnTypeName == "void" &&
                    it.invokes.any { call -> call.name == "getPaddingTop" } &&
                    it.invokes.any { call -> call.name == "setPadding" && call.paramCount == 4 }
            }
            val padding = StoryPlayerCompat.cover(cover.getMethodInstance(dex.loader), ImageView::class.java)
            val registered = hook(padding) { (it as ImageView).context }
            try {
                hook(binding.viewport) { binding.context.get(it) as? Context }
            } catch (error: Throwable) {
                registered.unhook()
                throw error
            }
            HookRuntime.log("[BiliCharm] STORY_STATUS_READY ${method.name}/${method.parameterCount} cover=${cover.name}")
        }.onFailure { HookRuntime.log("[BiliCharm] STORY_STATUS_BYPASS ${it.javaClass.simpleName}") }
    }

    private fun hook(inset: StoryPlayerCompat.TopInset, context: (Any) -> Context?) =
        HookRuntime.hookMethod(inset.method, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val target = p.thisObject ?: return
                val activity = context(target)?.activityOwner() ?: return
                if (activity.javaClass.name != STORY_ACTIVITY) return
                val nativeTop = activity.systemStatusBarTop()
                val revised = nativeTop?.let { inset.withoutSystemTop(p.args, it) }
                val ready = revised != null && canExtend(activity)
                synchronized(delayedByWindow) {
                    // Either request may arrive before the decor receives WindowInsets.
                    if (nativeTop == null || (revised != null && !ready)) {
                        delayedByWindow.getOrPut(activity) { WeakHashMap() }[target] = Redraw(inset, p.args.copyOf())
                    } else {
                        val waiting = delayedByWindow[activity]
                        waiting?.remove(target)
                        if (waiting?.isEmpty() == true) delayedByWindow.remove(activity)
                    }
                }
                if (ready) p.args = revised
            }
        })

    fun statusReady(activity: Activity) {
        if (activity.javaClass.name != STORY_ACTIVITY || !canExtend(activity)) return
        val nativeTop = activity.systemStatusBarTop() ?: return
        val candidates = synchronized(delayedByWindow) {
            delayedByWindow.remove(activity)?.toMap()
        } ?: return
        for ((target, redraw) in candidates) {
            val revised = redraw.inset.withoutSystemTop(redraw.args, nativeTop) ?: continue
            if (target is ImageView && target.paddingTop != nativeTop) continue
            runCatching { HookRuntime.invokeOriginalMethod(redraw.inset.method, target, revised) }
                .onFailure { HookRuntime.log("[BiliCharm] STORY_INSET_BYPASS ${it.javaClass.simpleName}") }
        }
    }

    private fun canExtend(activity: Activity): Boolean {
        if (!activity.acceptsPortraitInsets() || !settings.get().b("IMMERSIVE_STATUS_BAR")) return false
        return activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0
    }
}
