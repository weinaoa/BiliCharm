// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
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

        HookRuntime.hookMethod(method, object : MethodHook() {
            override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                val frame = chain.thisObject as View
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
                return null
            }
        })
        HookRuntime.log("STORY_NAV_MEDIA_READY")
    }
}
