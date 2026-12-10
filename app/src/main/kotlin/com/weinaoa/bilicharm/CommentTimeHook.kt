/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.function.Supplier

/** Changes only comment presentation; raw timestamps, IP text and click handlers stay native. */
internal class CommentTimeHook(private val settings: Supplier<Config>) {
    private val reported = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    fun install(dex: HostDex) {
        var count = 0
        for ((name, install) in listOf<Pair<String, () -> Unit>>(
            "comment3" to { installComment3(dex) }, "comment2" to { installComment2(dex) })) {
            try { install(); count++ }
            catch (error: Exception) { HookRuntime.log("COMMENT_TIME_ADAPTER_UNAVAILABLE adapter=$name $error") }
        }
        check(count > 0) { "No supported comment time renderer" }
        HookRuntime.log("COMMENT_TIME_READY adapters=$count")
    }

    private fun installComment3(dex: HostDex) {
        val locationData = dex.method("comment3 location") {
            searchPackages("com.bilibili.app.comment3.data.model")
            matcher { paramTypes(); returnType("java.lang.String"); usingStrings("IP属地：", "IP：") }
        }
        val location = locationData.getMethodInstance(dex.loader)
        val description = location.declaringClass
        val time = description.declaredFields.single { it.type == java.lang.Long::class.java }.apply { isAccessible = true }
        val rawLocation = description.declaredFields.single { it.type == String::class.java }.apply { isAccessible = true }
        description.getDeclaredConstructor(java.lang.Long::class.java, String::class.java)
        val combined = locationData.callers.distinctBy { it.descriptor }.single {
            it.className == description.name && it.paramCount == 0 && it.returnTypeName == "java.lang.String"
        }
        val stamp = combined.invokes.distinctBy { it.descriptor }.single {
            it.className == description.name && it.paramCount == 0 && it.returnTypeName == "java.lang.String" &&
                it.descriptor != locationData.descriptor
        }
        // c formats only the timestamp; a composes it with the native IP label. Hook both
        // entry points so an inlined call cannot bypass formatting or discard location.
        for ((method, includeLocation) in listOf(combined.getMethodInstance(dex.loader) to true, stamp.getMethodInstance(dex.loader) to false)) {
            HookRuntime.hookMethod(method, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable() || !settings.get().b("COMMENT_PRECISE_TIME")) return
                    val millis = time.get(param.thisObject) as? Long ?: return
                    val formatted = CommentTime.format(millis / 1000) ?: return
                    val ip = if (includeLocation) location.invoke(param.thisObject) as? String else null
                    if (includeLocation) {
                        val raw = rawLocation.get(param.thisObject) as? String
                        val kind = when { formatted.contains('年') -> "full"; formatted.contains('月') -> "year"; else -> "day" }
                        val shape = "$kind rawLocation=${when { raw == null -> "null"; raw.isEmpty() -> "empty"; else -> "present" }}"
                        if (reported.add(shape)) HookRuntime.log("COMMENT_TIME_RENDER $shape")
                    }
                    param.result = formatted + if (ip.isNullOrBlank()) "" else " $ip"
                }
            })
        }
    }

    private fun installComment2(dex: HostDex) {
        val timeDesc = dex.method("comment2 time description") {
            matcher { name("getTimeDesc"); paramTypes(); returnType("java.lang.CharSequence"); usingStrings(" - ") }
        }
        val renderer = timeDesc.getMethodInstance(dex.loader).declaringClass
        renderer.getDeclaredMethod("getLocation").also { require(it.returnType == CharSequence::class.java) }
        val fields = timeDesc.usingFields.map { it.field.getFieldInstance(dex.loader) }.distinct()
        val timeField = fields.single { it.type.name == "androidx.databinding.ObservableLong" }
        val stateField = fields.single { it.type == timeField.declaringClass }
        val modelField = fields.single { it.type == stateField.declaringClass && it.declaringClass == renderer }
        listOf(timeField, stateField, modelField).forEach { it.isAccessible = true }
        val get = timeField.type.getMethod("get").also { require(it.returnType == Long::class.javaPrimitiveType) }
        val shortTime = dex.method("comment2 short time") {
            matcher { declaredClass(renderer); paramTypes(); returnType("java.lang.CharSequence"); usingStrings(" - ", "月", "日") }
        }
        require(shortTime.usingFields.any { it.field.getFieldInstance(dex.loader) == timeField })
        for (method in listOf(timeDesc, shortTime).map { it.getMethodInstance(dex.loader) }) {
            HookRuntime.hookMethod(method, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable() || !settings.get().b("COMMENT_PRECISE_TIME")) return
                    val vm = modelField.get(param.thisObject) ?: return
                    val data = stateField.get(vm) ?: return
                    val time = timeField.get(data) ?: return
                    val millis = get.invoke(time) as Long
                    val formatted = CommentTime.format(millis / 1000) ?: return
                    param.result = formatted
                }
            })
        }
    }

}
