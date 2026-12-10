// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.Layout
import android.view.View
import org.luckypray.dexkit.result.FieldData
import org.luckypray.dexkit.result.MethodData

internal class LynxRankBindings(dex: HostDex) {
    private val uiPackage = "com.lynx.tasm.behavior.ui"
    private val base = "$uiPackage.LynxBaseUI"
    private val drawableType = "$uiPackage.utils.BackgroundDrawable"
    private val layoutWriter = dex.method("Lynx layout update") {
        matcher {
            declaredClass(base)
            paramTypes(List(16) { "int" } + "android.graphics.Rect"); returnType("void")
            addInvoke { declaredClass("java.lang.Float"); name("compare"); paramTypes("float", "float") }
        }
    }
    private val dimensions = resolveDimensions(dex)
    private val labelWriter = named(dex, base, "setAccessibilityLabel", "void")
    private val label = reader(dex, labelWriter.writtenField(base, "java.lang.String"), "java.lang.CharSequence")
    private val textLayout = dex.method("Lynx flattened text layout") {
        matcher { declaredClass("$uiPackage.text.FlattenUIText"); paramTypes(); returnType(Layout::class.java) }
    }.getMethodInstance(dex.loader)
    private val view = dex.method("Lynx native view") {
        matcher { declaredClass("$uiPackage.LynxUI"); paramTypes(); returnType(View::class.java) }
    }.getMethodInstance(dex.loader)
    private val backgroundWriter = named(dex, base, "setBackgroundColor", "void")
    private val backgroundField = backgroundWriter.usingFields.map { it.field }.distinctBy { it.descriptor }
        .single { it.className == base && it.typeName.startsWith("$uiPackage.utils.") }
        .getFieldInstance(dex.loader).apply { isAccessible = true }
    private val helperColor = backgroundWriter.invokes.single {
        it.className == backgroundField.type.name && it.paramTypeNames == listOf("int") && it.returnTypeName == "void"
    }.writtenField(backgroundField.type.name, "int").getFieldInstance(dex.loader).apply { isAccessible = true }
    private val nativeColor = named(dex, drawableType, "setColor", "void").writtenField(drawableType, "int")
        .getFieldInstance(dex.loader).apply { isAccessible = true }
    private val drawable = dex.method("Lynx background drawable access") {
        matcher {
            declaredClass(backgroundField.type); paramTypes(); returnType(drawableType)
            opNames(listOf("invoke-super", "move-result-object", "check-cast", "return-object"))
        }
    }.getMethodInstance(dex.loader)

    private fun resolveDimensions(dex: HostDex): List<java.lang.reflect.Method> {
        val sizeFields = layoutWriter.usingFields.filter { it.usingType.isWrite() }
            .map { it.field }.filter { it.className == base && it.typeName == "int" }.distinctBy { it.descriptor }
        val place = layoutWriter.invokes.single {
            it.className == base && it.paramTypeNames == listOf("int", "int") && it.returnTypeName == "void"
        }
        val originFields = place.usingFields.filter { it.usingType.isWrite() }
            .map { it.field }.filter { it.className == base && it.typeName == "int" }.distinctBy { it.descriptor }
        // The host compares width, height, left and top before applying the layout update.
        val compared = layoutWriter.usingFields.filter { it.usingType.isRead() }
            .map { it.field }.filter { it.className == base && it.typeName == "int" }.take(4)
        require(sizeFields.size >= 2 && originFields.size == 4 &&
            compared.map { it.descriptor } == (sizeFields.take(2) + originFields.take(2)).map { it.descriptor })
        return (originFields.take(2) + sizeFields.take(2)).map { reader(dex, it, "int") }
    }

    private fun reader(dex: HostDex, field: FieldData, type: String): java.lang.reflect.Method {
        val matches = mutableListOf<MethodData>()
        dex.each { reader ->
            matches += reader.findMethod {
                matcher { declaredClass(field.className); paramTypes(); returnType(type) }
            }.filter { method ->
                method.invokes.isEmpty() && method.usingFields.singleOrNull()?.let {
                    it.usingType.isRead() && it.field.descriptor == field.descriptor
                } == true
            }
        }
        return matches.single().getMethodInstance(dex.loader).apply { isAccessible = true }
    }

    private fun named(dex: HostDex, owner: String, method: String, type: String) =
        dex.method("Lynx $method") { matcher { declaredClass(owner); name(method); returnType(type) } }

    private fun MethodData.writtenField(owner: String, type: String): FieldData =
        usingFields.filter { it.usingType.isWrite() }.map { it.field }.distinctBy { it.descriptor }
            .single { it.className == owner && it.typeName == type }

    fun bounds(node: Any): Rect {
        val (x, y, width, height) = dimensions.map { (it.invoke(node) as Number).toInt() }
        return Rect(x, y, x + width, y + height)
    }

    fun label(node: Any) = label.invoke(node)?.toString()

    fun layout(node: Any): Layout? =
        if (textLayout.declaringClass.isInstance(node)) textLayout.invoke(node) as? Layout else null

    fun nativeBackground(node: Any): Drawable? =
        if (view.declaringClass.isInstance(node)) {
            (view.invoke(node) as? View)?.background?.takeIf { nativeColor.declaringClass.isInstance(it) }
        } else null

    fun background(node: Any, native: Drawable?): Pair<Drawable, Int>? {
        if (native != null) return native to nativeColor.getInt(native)
        val helper = backgroundField.get(node) ?: return null
        val shape = drawable.invoke(helper) as? Drawable ?: return null
        return shape to helperColor.getInt(helper)
    }
}
