/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier

internal class CommentFilterHook(private val settings: Supplier<Config>) {
    private val callbacks = mutableSetOf<Method>()
    private val reports = AtomicInteger()
    @Volatile private var cached: Pair<Config, CommentFilter>? = null

    private fun filter(): CommentFilter {
        val config = settings.get()
        return cached?.takeIf { it.first === config }?.second ?: CommentFilter(config).also { cached = config to it }
    }

    fun install(dex: HostDex) {
        val loader = dex.loader
        val prefix = "com.bapis.bilibili.main.community.reply.v1."
        runCatching { ComposeCommentFilter.install(loader, prefix, ::filter) }
            .onFailure { HookRuntime.log("COMMENT_FILTER_COMPOSE_UNAVAILABLE: $it") }
        val replies = listOf("MainListReply", "DetailListReply", "DialogListReply").map { Class.forName(prefix + it, false, loader) }
        val adapter = CommentFilterAdapter(Class.forName(prefix + "ReplyInfo", false, loader), replies)
        fun transform(value: Any?): Any? {
            val result = adapter.apply(value, filter())
            if (result.removed > 0) FeatureProbe.FILTER.applied()
            if (result.removed > 0 && reports.getAndIncrement() < 20) {
                // Never record comment text, user names, IDs or the user's rules.
                HookRuntime.log("COMMENT_FILTER_APPLIED type=${value!!.javaClass.simpleName} removed=${result.removed}")
            }
            return result.value
        }
        val endpoints = listOf("MainListReq", "DetailListReq", "DialogListReq").map { dex.rpc(prefix + it) }
        val moss = endpoints.map { it.declaringClass }.distinct().single()
        val handles = mutableListOf<MethodHook.Unhook>()
        try {
            for (endpoint in endpoints) {
                handles += HookRuntime.hookMethod(endpoint, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val receiver = param.args[1] ?: return
                        val onNext = receiver.javaClass.getMethod("onNext", Any::class.java)
                        synchronized(callbacks) {
                            if (onNext in callbacks) return
                            HookRuntime.hookMethod(onNext, object : MethodHook() {
                                override fun beforeHookedMethod(param: MethodHookParam) {
                                    param.args[0] = transform(param.args[0])
                                }
                            })
                            callbacks += onNext
                        }
                    }
                })
            }
            // Cached response entry points and native synchronous wrappers.
            val methods = replies.flatMap { type -> type.declaredMethods.filter {
                Modifier.isStatic(it.modifiers) && it.name == "parseFrom" && it.returnType == type
            } } + moss.declaredMethods.filter { it.returnType in replies }
            for (method in methods) handles += HookRuntime.hookMethod(method, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!param.hasThrowable()) param.result = transform(param.result)
                }
            })
        } catch (error: Throwable) {
            handles.forEach { it.unhook() }
            throw error
        }
        HookRuntime.log("COMMENT_FILTER_READY entryPoints=${handles.size} authorSources=${adapter.authorSources}")
    }
}
