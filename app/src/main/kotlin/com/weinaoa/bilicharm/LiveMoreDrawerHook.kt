/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.util.function.Supplier

/** 8.95: block swipe entry, preserving explicit entry and an already open drawer. */
internal class LiveMoreDrawerHook(private val settings: Supplier<Config>) {
    fun install(dex: HostDex) {
        val loader = dex.loader
        val drawer = Class.forName(DRAWER, false, loader)
        val base = drawer.superclass
        // Native observers pass true for slideRightToLeft and false for explicit entry.
        // U1/openDrawer are shared by both paths and must remain callable.
        val entry = dex.method("live more drawer swipe") {
            searchPackages("com.bilibili.bililive.room.ui.topic")
            matcher { paramTypes("boolean"); returnType("void"); usingStrings("userSlideOpenView openDrawer params:", ", showGiftPanel:") }
        }
        require(entry.invokes.any { it.returnTypeName == drawer.name && it.paramCount == 0 })
        val open = entry.getMethodInstance(loader)
        HookRuntime.hookMethod(open, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (p.args[0] == true && settings.get().b("LIVE_DISABLE_MORE_DRAWER")) p.setResult(null)
            }
        })
        HookRuntime.deoptimize(open)
        for (name in listOf("onInterceptTouchEvent", "onTouchEvent")) {
            HookRuntime.hookMethod(base.getDeclaredMethod(name, MotionEvent::class.java), object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    if (drawer.isInstance(p.thisObject) && settings.get().b("LIVE_DISABLE_MORE_DRAWER") &&
                        !visible(p.thisObject as View)) p.setResult(false)
                }
            })
        }
        HookRuntime.log("[BiliCharm] LIVE_MORE_DRAWER_READY gesture-only")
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
