/* SPDX-License-Identifier: GPL-3.0-or-later
 * Adapted from BiliRoaming's hook/JsonHook.kt (7c792dc8) for libxposed API 102.
 * Copyright (c) BiliRoaming authors and contributors. See LICENSE for the GPLv3 text.
 */
package com.weinaoa.bilicharm

import java.lang.reflect.Modifier
import java.lang.reflect.Type
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Supplier

internal class MinePageStyleHook(private val settings: Supplier<Config>) {
    fun install(dex: HostDex) {
        val loader = dex.loader
        val mine = dex.method("mine service groups model") {
            searchPackages("tv.danmaku.bili.ui")
            matcher { name("toString"); paramTypes(); returnType("java.lang.String"); usingStrings("AccountMine{mid=", ", showCreative=") }
        }.getMethodInstance(loader).declaringClass
        val sections = mine.getField("sectionListV2").genericType as java.lang.reflect.ParameterizedType
        val adapter = MinePageStyleAdapter(
            mine,
            sections.actualTypeArguments.single() as Class<*>,
            Class.forName("com.bilibili.okretro.GeneralResponse", false, loader)
        )
        val json = Class.forName("com.alibaba.fastjson.JSON", false, loader)
        // Include typed String/byte/char entry points: both HTTP responses and the
        // host's cached AccountMine can pass here. Repeated overload calls are idempotent.
        val methods = json.declaredMethods.filter {
            it.name == "parseObject" && Modifier.isStatic(it.modifiers) &&
                it.returnType == Any::class.java &&
                it.parameterTypes.any { parameter -> Type::class.java.isAssignableFrom(parameter) }
        }
        check(methods.isNotEmpty()) { "No supported typed JSON parser" }
        val reported = AtomicBoolean()
        val failed = AtomicBoolean()
        val callback = object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val mode = settings.get().s(MinePageStyle.KEY)
                if (MinePageStyle.sectionStyle(mode) == null) return
                try {
                    val changed = adapter.apply(param.result, mode)
                    if (changed > 0) FeatureProbe.MINE.applied()
                    if (changed > 0 && reported.compareAndSet(false, true)) {
                        HookRuntime.log("MINE_STYLE_APPLIED mode=$mode groups=$changed")
                    }
                } catch (error: ReflectiveOperationException) {
                    if (failed.compareAndSet(false, true)) {
                        HookRuntime.log("MINE_STYLE_BYPASS ${error.javaClass.simpleName}")
                    }
                }
            }
        }
        val handles = mutableListOf<MethodHook.Unhook>()
        try {
            for (method in methods) handles += HookRuntime.hookMethod(method, callback)
        } catch (error: Throwable) {
            handles.forEach { it.unhook() }
            throw error
        }
        HookRuntime.log("MINE_STYLE_READY parsers=${handles.size}")
    }
}
