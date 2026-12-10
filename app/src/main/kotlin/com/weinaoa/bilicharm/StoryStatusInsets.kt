// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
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
    private data class Redraw(val binding: StoryPlayerCompat.Binding, val viewport: Array<Any?>)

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
            HookRuntime.hookMethod(binding.viewport, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val player = p.thisObject ?: return
                    val activity = (binding.context.get(player) as? Context)?.activityOwner() ?: return
                    if (activity.javaClass.name != STORY_ACTIVITY) return

                    val nativeTop = activity.systemStatusBarTop()
                    val revised = nativeTop?.let { binding.withoutSystemTop(p.args, it) }
                    val ready = revised != null && canExtend(activity)
                    synchronized(delayedByWindow) {
                        // A viewport request can arrive before the decor has WindowInsets.
                        if (nativeTop == null || (revised != null && !ready)) {
                            delayedByWindow.getOrPut(activity) { WeakHashMap() }[player] =
                                Redraw(binding, p.args.copyOf())
                        } else {
                            val waiting = delayedByWindow[activity]
                            waiting?.remove(player)
                            if (waiting?.isEmpty() == true) delayedByWindow.remove(activity)
                        }
                    }
                    if (ready) p.args = revised
                }
            })
            HookRuntime.log("[BiliCharm] STORY_STATUS_READY ${binding.viewport.name}/${binding.viewport.parameterCount} context=${binding.context.name}")
        }.onFailure { HookRuntime.log("[BiliCharm] STORY_STATUS_BYPASS ${it.javaClass.simpleName}") }
    }

    fun statusReady(activity: Activity) {
        if (activity.javaClass.name != STORY_ACTIVITY || !canExtend(activity)) return
        val nativeTop = activity.systemStatusBarTop() ?: return
        val candidates = synchronized(delayedByWindow) {
            delayedByWindow.remove(activity)?.toMap()
        } ?: return
        for ((player, redraw) in candidates) {
            val revised = redraw.binding.withoutSystemTop(redraw.viewport, nativeTop) ?: continue
            runCatching { HookRuntime.invokeOriginalMethod(redraw.binding.viewport, player, revised) }
                .onFailure { HookRuntime.log("[BiliCharm] STORY_INSET_BYPASS ${it.javaClass.simpleName}") }
        }
    }

    private fun canExtend(activity: Activity): Boolean {
        if (!activity.acceptsPortraitInsets() || !settings.get().b("IMMERSIVE_STATUS_BAR")) return false
        return activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0
    }
}
