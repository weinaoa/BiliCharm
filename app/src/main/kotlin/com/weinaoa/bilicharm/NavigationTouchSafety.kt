// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object NavigationTouchSafety {
    private val protectedInsets = WeakHashMap<ViewGroup, WeakHashMap<Reservation, Int>>()
    private val ownedStreams = WeakHashMap<ViewGroup, NavigationTouchSequence>()
    private var installed = false

    fun install() {
        if (!installed) {
            val touchMethod = ViewGroup::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java)
            HookRuntime.hookMethod(touchMethod, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val handled = dispatch(p.thisObject as ViewGroup, p.args[0] as MotionEvent)
                    if (handled) p.setResult(true)
                }
            })
            installed = true
        }
    }

    private fun dispatch(surface: ViewGroup, event: MotionEvent): Boolean {
        val inset = protectedInsets[surface]?.values?.maxOrNull() ?: 0
        val stream = ownedStreams[surface] ?: run {
            if (inset <= 0 || event.actionMasked != MotionEvent.ACTION_DOWN) return false
            NavigationTouchSequence()
        }
        val checkVisibility = event.actionMasked == MotionEvent.ACTION_DOWN
        val visible = checkVisibility && surface.isShown &&
            generateSequence<View>(surface) { it.parent as? View }.all { it.alpha > .001f }
        val consumed = stream.onEvent(event.actionMasked, event.x, event.y, surface.width, surface.height, inset, visible)
        if (stream.consuming) ownedStreams[surface] = stream else ownedStreams.remove(surface)
        return consumed
    }

    /** A view can be shared by page padding, the dock, and a painted inset surface. */
    class Reservation {
        private var current: WeakReference<ViewGroup>? = null

        fun place(view: View?, inset: Int) {
            val target = if (inset > 0) view as? ViewGroup else null
            if (current?.get() !== target) {
                release()
                if (target != null) current = WeakReference(target)
            }
            if (target != null) protectedInsets.getOrPut(target) { WeakHashMap() }[this] = inset
        }

        fun release() {
            val view = current?.get()
            current = null
            if (view == null) return
            val requests = protectedInsets[view] ?: return
            requests.remove(this)
            if (requests.isEmpty()) protectedInsets.remove(view)
        }
    }
}
