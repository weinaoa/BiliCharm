// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.lang.ref.WeakReference
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicReference

/** A reused player can switch parts without changing its duration or container. */
internal class AirbornePoint(core: Any, item: Any, private val position: Int, private val duration: Int) {
    private val originalCore = WeakReference(core)
    private val originalItem = WeakReference(item)

    fun resolve(core: Any, item: Any?, length: Int): Int? = position.takeIf {
        core === originalCore.get() && item != null && item === originalItem.get() &&
            length == duration && it in 0 until length
    }
}

/** Use the player's own action toast so its layout follows the player into fullscreen. */
internal object AirborneReturn {
    private const val DURATION_MS = 8000L
    private const val ACTION_TOAST = 18
    private const val ACTION_CLICK = 1
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val current = AtomicReference<Prompt?>()

    private class Prompt(service: Any) : Runnable {
        private val owner = WeakReference(service)
        private val expires = SystemClock.elapsedRealtime() + DURATION_MS
        var toast: WeakReference<Any>? = null

        override fun run() {
            if (current.compareAndSet(this, null)) dismiss()
        }

        fun dismiss() {
            main.removeCallbacks(this)
            val service = owner.get() ?: return
            val message = toast?.get() ?: return
            runCatching { Reflector.callMethod(service, "dismissToast", message) }
                .onFailure { HookRuntime.log("AIRBORNE_DISMISS_FAILED: ${it.javaClass.simpleName}") }
        }

        fun click(action: () -> Unit) {
            if (!current.compareAndSet(this, null)) return
            dismiss()
            if (SystemClock.elapsedRealtime() < expires) {
                runCatching(action).onFailure { HookRuntime.log("AIRBORNE_RETURN_FAILED: ${it.javaClass.simpleName}") }
            }
        }
    }

    fun clear() {
        val old = current.getAndSet(null) ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) old.dismiss() else main.post { old.dismiss() }
    }

    fun show(player: Any, title: String, label: String, action: () -> Unit): Boolean {
        val service = Reflector.callMethod(player, "getToastService") ?: return false
        val loader = player.javaClass.classLoader
        val type = loader.loadClass("tv.danmaku.biliplayerv2.widget.toast.PlayerToast\$Builder")
        val callback = type.methods.single { it.name == "messageClickListener" && it.parameterCount == 1 }
        val listener = callback.parameterTypes.single()
        require(listener.isInterface)
        val click = listener.getMethod("onActionWithCollapse", Integer.TYPE, java.lang.Boolean.TYPE)
        require(click.returnType == Void.TYPE)
        val prompt = Prompt(service)
        val proxy = Proxy.newProxyInstance(loader, arrayOf(listener)) { self, method, args ->
            when {
                method == click -> {
                    if (args?.firstOrNull() == ACTION_CLICK) prompt.click(action)
                    null
                }
                method.name == "hashCode" -> System.identityHashCode(self)
                method.name == "equals" -> self === args?.firstOrNull()
                method.name == "toString" -> "BiliCharmAirborneReturn"
                else -> null
            }
        }
        val builder = type.getConstructor().newInstance()
        Reflector.callMethod(builder, "toastItemType", ACTION_TOAST)
        Reflector.callMethod(builder, "duration", DURATION_MS)
        Reflector.callMethod(builder, "setExtraString", "extra_title", title)
        Reflector.callMethod(builder, "setExtraString", "extra_action_text", label)
        callback.invoke(builder, proxy)
        val message = Reflector.callMethod(builder, "build") ?: return false
        prompt.toast = WeakReference(message)
        current.set(prompt)
        return try {
            Reflector.callMethod(service, "showToast", message)
            main.postDelayed(prompt, DURATION_MS)
            true
        } catch (error: Throwable) {
            prompt.run()
            throw error
        }
    }
}
