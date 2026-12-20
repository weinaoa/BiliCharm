/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Modifier
import java.util.function.Supplier

/** Block swipe entry, preserving explicit entry and an already open drawer. */
internal class LiveMoreDrawerHook(private val settings: Supplier<Config>) {
    fun install(dex: HostDex) {
        val loader = dex.loader
        val drawer = Class.forName(DRAWER, false, loader)
        val base = drawer.superclass
        // The fragment's onViewCreated also logs these strings. Only the shared
        // click/swipe dispatcher reads its own drawer through a no-argument getter.
        val candidates = dex.drawerEntries(drawer)
        val (open, swipeArgument) = candidates.singleOrNull()
            ?: throw NoSuchMethodException("live more drawer swipe: ${candidates.size} verified candidates")
        HookRuntime.hookMethod(open, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (LiveGesturePolicy.blockMoreDrawer(settings.get(), p.args[swipeArgument])) {
                    p.setResult(null)
                    FeatureProbe.DRAWER.applied()
                }
            }
        })
        HookRuntime.deoptimize(open)
        for (name in listOf("onInterceptTouchEvent", "onTouchEvent")) {
            HookRuntime.hookMethod(base.getDeclaredMethod(name, MotionEvent::class.java), object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    if (drawer.isInstance(p.thisObject) && settings.get().b("LIVE_DISABLE_MORE_DRAWER") &&
                        !visible(p.thisObject as View)) {
                        p.setResult(false)
                        FeatureProbe.DRAWER.applied()
                    }
                }
            })
        }
        HookRuntime.log("[BiliCharm] LIVE_MORE_DRAWER_READY gesture-only argument=$swipeArgument")
    }

    private fun HostDex.drawerEntries(drawer: Class<*>) = buildList {
        each { bridge ->
            val matches = bridge.findMethod("drawer open") {
                searchPackages("com.bilibili.bililive.room.ui.topic")
                matcher {
                    returnType("void")
                    usingStrings("userSlideOpenView openDrawer params:", ", showGiftPanel:")
                }
            }
            for (entry in matches) {
                val index = LiveGesturePolicy.drawerSwipeArgument(entry.className, entry.paramTypeNames,
                    Modifier.isStatic(entry.modifiers)) ?: continue
                if (entry.invokes.none { it.className == entry.className &&
                        it.returnTypeName == drawer.name && it.paramCount == 0 }) continue
                add(entry.getMethodInstance(loader) to index)
            }
        }
    }

    companion object {
        private const val DRAWER = "com.bilibili.bililive.room.ui.topic.widget.LiveDrawerLayout"

        /** Native drawer visibility also covers the opening/closing animation, unlike isOpen. */
        fun find(root: View): View? {
            if (root.javaClass.name == DRAWER) return root
            if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i))?.let { return it }
            return null
        }

        // The host binds this drawer to the physical right edge via slideRightToLeft.
        @android.annotation.SuppressLint("RtlHardcoded")
        fun visible(drawer: View?): Boolean = drawer != null && drawer.isShown &&
            runCatching { Reflector.callMethod(drawer, "isDrawerVisible", android.view.Gravity.RIGHT) as Boolean }
                .getOrDefault(true)
    }
}
