// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** The transient notice and the chat list have separate delivery paths, including local arrivals. */
internal object LiveJoinMessages {
    fun install(dex: HostDex, settings: () -> Config) {
        val behavior = "com.bilibili.bililive.interaction.behaviorarea.LiveBehaviorVO"
        val isEnter = dex.loader.loadClass(behavior).getMethod("isEnterBehavior")
        require(isEnter.returnType == Boolean::class.javaPrimitiveType)
        for (chat in listOf(true, false)) {
            val path = if (chat) "chat" else "notice"
            try {
                val target = dex.method("live arrival $path") {
                    searchPackages("com.bilibili.bililive.room.ui")
                    matcher {
                        paramTypes(behavior)
                        returnType("void")
                        addInvoke { declaredClass(behavior); name("isEnterBehavior"); paramTypes(); returnType("boolean") }
                        if (chat) addInvoke {
                            declaredClass("com.bilibili.bililive.interaction.msg.LiveBehaviorMsgV3")
                            name("<init>"); paramTypes(behavior)
                        } else addInvoke {
                            declaredClass(behavior); name("isRankTop3"); paramTypes(); returnType("boolean")
                        }
                    }
                }.getMethodInstance(dex.loader)
                HookRuntime.hookMethod(target, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val message = param.args.singleOrNull() ?: return
                        if (!LiveComponent.JOIN.hidden(settings())) return
                        if (isEnter.invoke(message) == true) {
                            param.setResult(null)
                            LiveComponent.JOIN.applied()
                        }
                    }
                })
            } catch (error: Throwable) {
                FeatureAdapter.JOIN.failure("定位失败", error)
                HookRuntime.log("LIVE_JOIN_UNSUPPORTED $path: $error")
            }
        }
    }
}
