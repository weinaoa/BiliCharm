// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object StoryPlayerCompat {
    data class Binding(val viewport: TopInset, val context: Field)

    // The live shader's margin follows the media reservation, not the title's margin.
    fun shadeScale(top: Int, height: Int, parentHeight: Int): Float {
        if (height <= 0 || parentHeight <= top + height) return 1f
        return (parentHeight - top).toFloat() / height
    }

    // A landscape live preview is anchored to the room's top. The player offset is relative
    // to the frame center, which moves down by half the restored bottom reservation.
    fun liveOffset(native: Int, extension: Int, frameHeight: Int, pageHeight: Int): Int {
        if (native >= 0 || frameHeight != pageHeight || extension <= 0 || extension >= frameHeight) return native
        return native - extension / 2
    }

    class TopInset(val method: Method, val topIndex: Int) {
        fun withoutSystemTop(values: Array<Any?>, nativeTop: Int): Array<Any?>? {
            if (nativeTop <= 0 || values.size != method.parameterCount || values.getOrNull(topIndex) != nativeTop) {
                return null
            }
            return values.copyOf().also { it[topIndex] = 0 }
        }
    }

    fun cover(setter: Method, imageType: Class<*>): TopInset {
        require(imageType.isAssignableFrom(setter.declaringClass) && !Modifier.isStatic(setter.modifiers))
        require(setter.returnType == Void.TYPE && setter.parameterTypes.singleOrNull() == Int::class.javaPrimitiveType)
        return TopInset(setter, 0)
    }

    fun resolve(viewport: Method, contextType: Class<*>): Binding {
        val top = when (viewport.parameterCount) {
            2 -> 1
            5 -> 2
            else -> throw NoSuchMethodException("Unsupported story viewport argument count")
        }
        if (Modifier.isStatic(viewport.modifiers) || viewport.returnType != Void.TYPE ||
            viewport.parameterTypes.any { it != Int::class.javaPrimitiveType }) {
            throw NoSuchMethodException("Unsupported story viewport signature")
        }
        val context = viewport.declaringClass.declaredFields.singleOrNull {
            !Modifier.isStatic(it.modifiers) && contextType.isAssignableFrom(it.type)
        } ?: throw NoSuchMethodException("Expected one context field for the story viewport")
        context.isAccessible = true
        viewport.isAccessible = true
        return Binding(TopInset(viewport, top), context)
    }
}
