// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.Layout
import android.view.View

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
    private val sizeFields = layoutWriter.usingFields.filter { it.usingType.isWrite() }
        .map { it.field }.filter { it.className == base && it.typeName == "int" }.distinctBy { it.descriptor }
    private val originFields = resolveOrigins()
    private val dimensions = (originFields.take(2) + sizeFields.take(2)).map { reader(dex, it, "int") }
    private val labelWriter = named(dex, base, "setAccessibilityLabel", "void")
    private val label = reader(dex, labelWriter.writtenField(base, "java.lang.String"), "java.lang.CharSequence")
    private val flatText = "$uiPackage.text.FlattenUIText"
    private val textLayout = dex.optionalMethod("Lynx flattened text layout") {
        matcher { declaredClass(flatText); paramTypes(); returnType(Layout::class.java) }
    }?.getMethodInstance(dex.loader)
    private val drawnLayout = if (textLayout != null) null else {
        val draw = dex.method("Lynx flattened text draw") {
            matcher {
                declaredClass(flatText); paramTypes("android.graphics.Canvas"); returnType("void")
                addInvoke { declaredClass(Layout::class.java); name("draw"); paramTypes("android.graphics.Canvas") }
            }
        }
        draw.usingFields.filter { it.usingType.isRead() && it.field.className == flatText &&
            it.field.typeName == Layout::class.java.name }.map { it.field }.distinctBy { it.descriptor }
            .single().getFieldInstance(dex.loader).apply { isAccessible = true }
    }
    val anchorSource = runCatching { LiveAnchorSource(dex) }
        .onFailure { HookRuntime.log("LIVE_ANCHOR_SOURCE_UNSUPPORTED: $it") }.getOrNull()

    // setWidth is obfuscated in older Lynx builds. Match the field verified by resolveOrigins.
    val widthWriter = runCatching {
        val matches = mutableListOf<MethodRef>()
        dex.each { reader ->
            matches += reader.findMethod("Lynx width setter") {
                matcher {
                    declaredClass(base); paramTypes("int"); returnType("void")
                    opNames(listOf("iput", "invoke-virtual", "return-void"))
                }
            }.filter { method ->
                method.usingFields.singleOrNull()?.let {
                    it.usingType.isWrite() && it.field.descriptor == sizeFields.first().descriptor
                } == true && method.invokes.singleOrNull()?.let {
                    it.className == base && it.paramCount == 0 && it.returnTypeName == "void"
                } == true
            }
        }
        matches.single().getMethodInstance(dex.loader).apply { isAccessible = true }
    }.onFailure { HookRuntime.log("LIVE_ANCHOR_WIDTH_UNSUPPORTED: $it") }.getOrNull()

    // setPosition writes drawing X, drawing Y, local Y, local X. The local X field
    // and the pair of writes in setLeft distinguish the setter from setTop.
    class RankPosition(private val origin: java.lang.reflect.Field, private val setter: java.lang.reflect.Method) {
        fun left(node: Any) = origin.getInt(node)
        fun move(node: Any, x: Int) { setter.invoke(node, x) }
    }

    val rankPosition = runCatching {
        val matches = mutableListOf<MethodRef>()
        dex.each { reader ->
            matches += reader.findMethod("Lynx rank left setter") {
                matcher {
                    declaredClass(base); paramTypes("int"); returnType("void")
                    opNames(listOf("iput", "iput", "invoke-virtual", "return-void"))
                }
            }.filter { method ->
                val fields = method.usingFields
                fields.size == 2 && fields.all { it.usingType.isWrite() } &&
                    fields.first().field.descriptor == originFields.first().descriptor &&
                    fields.last().field.descriptor == originFields.last().descriptor &&
                    method.invokes.singleOrNull()?.let {
                        it.className == base && it.paramCount == 0 && it.returnTypeName == "void"
                    } == true
            }
        }
        val origin = originFields.last().getFieldInstance(dex.loader).apply { isAccessible = true }
        RankPosition(origin, matches.single().getMethodInstance(dex.loader).apply { isAccessible = true })
    }.onFailure { HookRuntime.log("LIVE_RANK_LEFT_UNSUPPORTED: $it") }.getOrNull()

    fun textField() = drawnLayout ?: requireNotNull(textLayout).declaringClass.declaredFields.single {
        it.type == Layout::class.java && !java.lang.reflect.Modifier.isStatic(it.modifiers)
    }.apply { isAccessible = true }

    private val view = dex.method("Lynx native view") {
        matcher { declaredClass("$uiPackage.LynxUI"); paramTypes(); returnType(View::class.java) }
    }.getMethodInstance(dex.loader)
    private val backgroundWriter = named(dex, base, "setBackgroundColor", "void")
    private val backgroundField = backgroundWriter.usingFields.map { it.field }.distinctBy { it.descriptor }
        .single { it.className == base && it.typeName.startsWith("$uiPackage.utils.") }
        .getFieldInstance(dex.loader).apply { isAccessible = true }
    private val colorWriter = backgroundWriter.invokes.single {
        it.className == backgroundField.type.name && it.paramTypeNames == listOf("int") && it.returnTypeName == "void"
    }
    private val helperColor = colorWriter.writtenField(backgroundField.type.name, "int").getFieldInstance(dex.loader).apply { isAccessible = true }
    private val nativeColor = named(dex, drawableType, "setColor", "void").writtenField(drawableType, "int")
        .getFieldInstance(dex.loader).apply { isAccessible = true }
    private val drawable = dex.optionalMethod("Lynx background drawable access") {
        matcher {
            declaredClass(backgroundField.type); paramTypes(); returnType(drawableType)
            opNames(listOf("invoke-super", "move-result-object", "check-cast", "return-object"))
        }
    }?.getMethodInstance(dex.loader)
    private val cachedDrawable = if (drawable != null) null else {
        require(colorWriter.invokes.any { it.className == drawableType && it.name == "setColor" })
        val parent = requireNotNull(backgroundField.type.superclass)
        val shape = requireNotNull(nativeColor.declaringClass.superclass)
        require(Drawable::class.java.isAssignableFrom(shape))
        colorWriter.usingFields.single {
            it.usingType.isRead() && it.field.className == parent.name && it.field.typeName == shape.name
        }.field.getFieldInstance(dex.loader).apply { isAccessible = true }
    }

    private fun resolveOrigins(): List<FieldRef> {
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
        return originFields
    }

    private fun reader(dex: HostDex, field: FieldRef, type: String): java.lang.reflect.Method {
        val matches = mutableListOf<MethodRef>()
        dex.each { reader ->
            matches += reader.findMethod("Lynx reader ${field.className} $type") {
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
        dex.method("Lynx $owner $method $type") { matcher { declaredClass(owner); name(method); returnType(type) } }

    private fun MethodRef.writtenField(owner: String, type: String): FieldRef =
        usingFields.filter { it.usingType.isWrite() }.map { it.field }.distinctBy { it.descriptor }
            .single { it.className == owner && it.typeName == type }

    fun bounds(node: Any): Rect {
        val (x, y, width, height) = dimensions.map { (it.invoke(node) as Number).toInt() }
        return Rect(x, y, x + width, y + height)
    }

    fun label(node: Any) = label.invoke(node)?.toString()

    fun nativeView(node: Any): View? =
        if (view.declaringClass.isInstance(node)) view.invoke(node) as? View else null

    fun layout(node: Any): Layout? =
        when {
            textLayout != null && textLayout.declaringClass.isInstance(node) -> textLayout.invoke(node) as? Layout
            drawnLayout != null && drawnLayout.declaringClass.isInstance(node) -> drawnLayout.get(node) as? Layout
            else -> null
        }

    fun nativeBackground(node: Any): Drawable? =
        if (view.declaringClass.isInstance(node)) {
            (view.invoke(node) as? View)?.background?.takeIf { nativeColor.declaringClass.isInstance(it) }
        } else null

    fun background(node: Any, native: Drawable?): Pair<Drawable, Int>? {
        if (native != null) return native to nativeColor.getInt(native)
        val helper = backgroundField.get(node) ?: return null
        val shape = (drawable?.invoke(helper) ?: cachedDrawable?.get(helper)) as? Drawable ?: return null
        if (!nativeColor.declaringClass.isInstance(shape)) return null
        return shape to helperColor.getInt(helper)
    }
}
