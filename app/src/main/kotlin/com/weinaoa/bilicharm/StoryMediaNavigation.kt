// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.function.Consumer

/** Let Story paint the video in the space reserved for its bottom controls. */
internal object StoryMediaNavigation {
    fun install(dex: HostDex, enabled: (Activity) -> Boolean) {
        val measure = dex.method("story media frame measurement") {
            searchPackages("com.bilibili.video.story.view")
            matcher {
                name("onMeasure")
                paramTypes("int", "int")
                returnType("void")
                usingStrings("StoryVideoFrameLayout onMeasure widthMeasureSpec:", " expectHeight:")
            }
        }
        val method = measure.getMethodInstance(dex.loader)
        require(View::class.java.isAssignableFrom(method.declaringClass))
        val setter = dex.method("story media bottom reservation") {
            matcher {
                declaredClass(method.declaringClass)
                paramTypes("int")
                returnType("void")
                usingStrings("screenSize container changed bottom:")
            }
        }
        val reservation = setter.usingFields.single {
            it.usingType.isWrite() && it.field.className == measure.className && it.field.typeName == "int"
        }.field
        require(measure.usingFields.any { it.usingType.isRead() && it.field.descriptor == reservation.descriptor })
        val field = reservation.getFieldInstance(dex.loader).apply { isAccessible = true }
        require(Modifier.isStatic(field.modifiers))

        val extensions = WeakHashMap<View, Int>()
        HookRuntime.hookMethod(method, object : MethodHook() {
            override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                val frame = chain.thisObject as View
                extensions.remove(frame)
                val owner = frame.context.activityOwner() ?: return chain.proceed()
                if (owner.javaClass.name != STORY_ACTIVITY || !enabled(owner)) return chain.proceed()
                val widthSpec = chain.args[0] as Int
                val heightSpec = chain.args[1] as Int
                if (View.MeasureSpec.getMode(heightSpec) != View.MeasureSpec.EXACTLY) return chain.proceed()
                val height = View.MeasureSpec.getSize(heightSpec)
                val reserved = field.getInt(null)
                if (reserved <= 0 || reserved >= height) return chain.proceed()
                val expanded = View.MeasureSpec.makeMeasureSpec(height + reserved, View.MeasureSpec.EXACTLY)
                chain.proceed(arrayOf(widthSpec, expanded))
                // Some host layouts use their own maximum height. Retain those measurements.
                if (frame.measuredHeight != height) {
                    return HookRuntime.invokeOriginalMethod(method, frame, arrayOf(widthSpec, heightSpec))
                }
                if (frame.id != View.NO_ID) extensions[frame] = reserved
                return null
            }
        })
        HookRuntime.log("STORY_NAV_MEDIA_READY")
        runCatching { installLiveOffset(dex, extensions, enabled) }
            .onFailure { HookRuntime.log("STORY_NAV_LIVE_BYPASS: $it") }
    }

    private fun installLiveOffset(dex: HostDex, extensions: Map<View, Int>, enabled: (Activity) -> Boolean) {
        // The collapse animation also calls the calculator. Only adjust the live holder's player offset.
        val calculate = dex.method("story live player placement") {
            searchPackages("com.bilibili.video.story.helper")
            matcher {
                paramTypes("android.content.Context", "int", "int", "float")
                returnType("int")
                usingStrings("SHARE_PLAYER_DISPLAY_LIVE")
            }
        }
        val update = calculate.callers.distinctBy { it.descriptor }.single {
            it.className.startsWith("com.bilibili.video.story.") &&
                it.paramTypeNames == listOf("float") && it.returnTypeName == "void"
        }
        val offset = update.usingFields.single {
            it.usingType.isWrite() && it.field.className == update.className && it.field.typeName == "int"
        }.field
        val getter = dex.method("story live holder offset") {
            matcher { declaredClass(update.className); paramCount(0); returnType("int") }
        }
        require(getter.usingFields.single().let { it.usingType.isRead() && it.field.descriptor == offset.descriptor })
        val controller = update.invokes.distinctBy { it.descriptor }.single {
            it.paramCount == 0 && it.returnTypeName.startsWith("com.bilibili.video.story.action.")
        }.getMethodInstance(dex.loader).apply { isAccessible = true }
        val method = getter.getMethodInstance(dex.loader)
        require(!Modifier.isStatic(method.modifiers) && View::class.java.isAssignableFrom(controller.returnType))
        require(controller.declaringClass.isAssignableFrom(method.declaringClass))

        HookRuntime.hookMethod(method, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val native = param.result as? Int ?: return
                if (native >= 0) return
                val page = controller.invoke(param.thisObject) as? View ?: return
                val owner = page.context.activityOwner() ?: return
                if (owner.javaClass.name != STORY_ACTIVITY || !enabled(owner)) return
                val id = owner.resources.externalIdentifier("video_view", "id", owner.packageName)
                val frame = owner.findViewById<View>(id) ?: return
                val extra = extensions[frame] ?: return
                param.result = StoryPlayerCompat.liveOffset(native, extra, frame.measuredHeight, page.height)
            }
        })
        HookRuntime.log("STORY_NAV_LIVE_READY")
    }
}
