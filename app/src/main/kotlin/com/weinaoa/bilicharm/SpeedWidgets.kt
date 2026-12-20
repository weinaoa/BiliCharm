// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.allViews

internal object SpeedWidgets {
    private const val PACKAGE = "com.bilibili.playerbizcommonv2.widget.speed."
    const val COMPOSE_WIDGET = PACKAGE + "TripleSpeedFunctionWidgetV2"

    fun types(dex: HostDex): List<Class<*>> {
        val types = mutableListOf<Class<*>>()
        dex.each { bridge ->
            for (base in listOf("androidx.recyclerview.widget.RecyclerView\$Adapter", "tv.danmaku.biliplayerv2.widget.AbsFunctionWidget")) {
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
            if (owner.superclass?.name != "tv.danmaku.biliplayerv2.widget.AbsFunctionWidget") continue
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
