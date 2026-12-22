// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import java.lang.reflect.Modifier

/** Let the host calculate its own empty-slot inset, including its per-room chat expansion. */
internal object LivePromotionWidth {
    fun install(dex: HostDex, settings: () -> Config) {
        val stretch = dex.method("live chat stretch") {
            matcher {
                paramTypes()
                returnType("void")
                addInvoke {
                    declaredClass("com.bilibili.app.comm.list.widget.utils.PaddingUtilsKt")
                    name("setPaddingRight")
                    paramTypes("android.view.View", "int")
                }
                addInvoke { declaredClass("android.animation.ValueAnimator"); name("ofInt") }
            }
        }
        val calculator = stretch.invokes.single { method ->
            method.returnTypeName == "int" && method.paramCount == 1 &&
                method.className.startsWith(stretch.className + "$") && Modifier.isStatic(method.modifiers)
        }
        val tags = calculator.usingFields.map { it.field }
            .filter { it.className.endsWith(".LiveItemConfigConstants\$Tag") }.map { it.name }
        require("CARD_TAG" in tags && "PENDANT_TAG" in tags)
        // Both the getter-based and field-based implementations null-check their slot state.
        require(calculator.opNames.take(2) == listOf("const/4", "if-eqz"))
        val target = calculator.getMethodInstance(dex.loader)
        require(!target.parameterTypes.single().isPrimitive)
        fun emptyInset() = HookRuntime.invokeOriginalMethod(target, null, arrayOfNulls<Any>(1)) as Int
        HookRuntime.hookMethod(target, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (param.args[0] == null || !LiveComponent.PROMOTION.hidden(settings())) return
                val empty = emptyInset()
                if (empty >= 0) param.setResult(empty)
            }
        })
        // A deep link may open the first room before the uncached DexKit pass finishes.
        StartupActivities.onAlreadyResumed { activity ->
            if (activity.javaClass.name != "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3" ||
                !LiveComponent.PROMOTION.hidden(settings())) return@onAlreadyResumed
            fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
            val chat = activity.findViewById<View>(id("interaction_container")) ?: return@onAlreadyResumed
            val area = chat.findViewById<View>(id("danmaku_list_area")) ?: return@onAlreadyResumed
            val inset = emptyInset()
            if (inset in 0 until area.paddingRight) {
                area.setPadding(area.paddingLeft, area.paddingTop, inset, area.paddingBottom)
            }
        }
    }
}
