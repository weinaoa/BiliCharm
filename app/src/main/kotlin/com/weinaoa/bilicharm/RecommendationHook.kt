// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** Skip the native history size cut. The host owns ordering, dividers and pagination. */
internal object RecommendationHook {
    const val QUERY = "home recommendation history slice v2"

    fun install(dex: HostDex, config: () -> Config) {
        val reducer = dex.method(QUERY) {
            searchPackages("com.bilibili.pegasus")
            matcher {
                paramCount(2)
                returnType("java.lang.Object")
                usingStrings("RefreshCompleteAction length ", "PegasusFeedsReducer", ", keptOldSize=")
                addInvoke {
                    declaredClass("com.bilibili.pegasus.data.request.PegasusResponseWrapper")
                    name("getConfig")
                    paramCount(0)
                }
            }
        }
        val calls = reducer.invokes.distinctBy { it.descriptor }
        check(calls.any { it.className.startsWith("kotlin.collections.") && it.name == "slice" &&
            it.paramTypeNames == listOf("java.util.List", "kotlin.ranges.IntRange") })
        check(calls.any { it.className.startsWith("kotlin.ranges.") && it.name == "coerceAtMost" &&
            it.paramTypeNames == listOf("int", "int") })
        val model = calls.single {
            it.className == "com.bilibili.pegasus.data.request.PegasusResponseWrapper" &&
                it.name == "getConfig" && it.paramCount == 0
        }.returnTypeName
        // The config and its accessor are both obfuscated. Accept only the unique int
        // reader used by the refresh reducer, with the host's positive/zero/negative policy.
        val limit = calls.single { it.className == model && it.paramCount == 0 && it.returnTypeName == "int" }
        val read = limit.usingFields.single()
        check(read.usingType.isRead() && read.field.className == model && read.field.typeName == "int")
        check(limit.opNames.take(4) == listOf("iget", "if-lez", "return", "if-gez"))
        check(limit.callers.distinctBy { it.descriptor }.single().descriptor == reducer.descriptor)
        val getter = limit.getMethodInstance(dex.loader)
        HookRuntime.deoptimize(reducer.getMethodInstance(dex.loader))
        HookRuntime.hookMethod(getter, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val original = param.getResult() as? Int ?: return
                val effective = RecommendationHistory.limit(original, config())
                if (effective == original) return
                param.setResult(effective)
                FeatureProbe.HISTORY.applied()
                DiagnosticLogs.record("RECOMMENDATION_HISTORY", "nativeLimit=$original trim=false")
            }
        })
        HookRuntime.log("RECOMMENDATION_HISTORY_READY")
    }
}
