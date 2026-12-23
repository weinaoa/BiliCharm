// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.allViews

internal object SpeedWidgets {
    private const val PACKAGE = "com.bilibili.playerbizcommonv2.widget.speed."
    private const val FUNCTION_WIDGET = "tv.danmaku.biliplayerv2.widget.AbsFunctionWidget"

    // The widget tag survives obfuscation on 9.x. The speed menu shares its package
    // and base class, so neither of those alone identifies the temporary-speed tip.
    fun composeTipOwner(dex: HostDex): String? = runCatching {
        dex.method("temporary speed widget tag") {
            searchPackages(PACKAGE.removeSuffix("."))
            matcher {
                declaredClass { superClass(FUNCTION_WIDGET) }
                paramCount(0)
                returnType("java.lang.String")
                usingStrings("TripleSpeedFunctionWidgetV2")
            }
        }.className
    }.onFailure { HookRuntime.log("PLAYER_COMPOSE_TIP_UNAVAILABLE: $it") }.getOrNull()

    fun types(dex: HostDex): List<Class<*>> {
        val types = mutableListOf<Class<*>>()
        dex.each { bridge ->
            for (base in listOf("androidx.recyclerview.widget.RecyclerView\$Adapter", FUNCTION_WIDGET)) {
                val candidates = bridge.findClass("speed $base") {
                    searchPackages(PACKAGE.removeSuffix("."))
                    matcher { superClass(base) }
                }
                types += candidates.filter { it.typeName.substringBeforeLast('.') + "." == PACKAGE }
                    .map { it.getInstance(dex.loader) }
            }
        }
        return types.distinct()
    }

    fun onViewCreated(types: List<Class<*>>, receive: (Class<*>, View) -> Unit): Int {
        var registered = 0
        for (owner in types) {
            if (owner.superclass?.name != FUNCTION_WIDGET) continue
            val callback = object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    (param.result as? View)?.let { receive(owner, it) }
                }
            }
            for (method in owner.declaredMethods) {
                if (method.parameterTypes.singleOrNull() == Context::class.java &&
                    View::class.java.isAssignableFrom(method.returnType)) {
                    HookRuntime.hookMethod(method, callback)
                    registered++
                }
            }
        }
        return registered
    }

    fun caption(root: View, accepts: (CharSequence) -> Boolean): TextView? =
        root.allViews.filterIsInstance<TextView>().firstOrNull { accepts(it.text) }

    fun ancestors(label: View, root: View): Sequence<View> =
        generateSequence(label) { if (it === root) null else it.parent as? View }
}
