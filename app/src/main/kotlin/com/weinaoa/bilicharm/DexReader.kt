// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.result.MethodData
import org.luckypray.dexkit.wrap.DexClass
import org.luckypray.dexkit.wrap.DexField
import org.luckypray.dexkit.wrap.DexMethod

/** Query keys are scoped to one APK. Include variable matcher arguments in the label. */
internal class DexReader(
    private val slot: Int,
    private val index: DexIndex,
    open: () -> DexKitBridge?
) : AutoCloseable {
    private val bridge = lazy(open)
    private val live = mutableMapOf<String, MethodData>()

    private fun remember(data: MethodData): String {
        live[data.descriptor] = data
        return data.descriptor
    }

    fun findMethod(label: String, query: FindMethod.() -> Unit) =
        index.lookup("$slot:method:$label") {
            bridge.value?.findMethod(query)?.map(::remember).orEmpty()
        }.map { MethodRef(this, it) }

    fun findClass(label: String, query: FindClass.() -> Unit) =
        index.lookup("$slot:class:$label") {
            bridge.value?.findClass(query)?.map { it.descriptor }.orEmpty()
        }.map(::DexClass)

    fun metadata(id: String, property: String, load: (MethodData) -> List<String>) =
        index.lookup("$slot:$property:$id") {
            load(live[id] ?: checkNotNull(bridge.value?.getMethodData(id)))
        }

    fun related(id: String, property: String, load: (MethodData) -> List<MethodData>) =
        metadata(id, property) { load(it).map(::remember) }.map { MethodRef(this, it) }

    override fun close() {
        live.clear()
        if (bridge.isInitialized()) bridge.value?.close()
    }
}

/** Read only the edges actually inspected by the original matcher, including duplicates and order. */
internal class MethodRef(private val reader: DexReader, val descriptor: String) {
    private val signature by lazy { DexMethod(descriptor) }
    val className get() = signature.className
    val name get() = signature.name
    val paramTypeNames get() = signature.paramTypeNames
    val paramCount get() = paramTypeNames.size
    val returnTypeName get() = signature.returnTypeName
    val modifiers get() = reader.metadata(descriptor, "flags") { listOf(it.modifiers.toString()) }.single().toInt()
    val invokes by lazy { reader.related(descriptor, "calls") { it.invokes } }
    val callers by lazy { reader.related(descriptor, "callers") { it.callers } }
    val opNames get() = reader.metadata(descriptor, "ops") { it.opNames }
    val usingStrings by lazy { reader.metadata(descriptor, "strings") { it.usingStrings } }
    val usingFields by lazy {
        reader.metadata(descriptor, "fields") { data ->
            data.usingFields.map {
                val access = when {
                    it.usingType.isRead() -> "R"
                    it.usingType.isWrite() -> "W"
                    else -> error("Unknown field access")
                }
                access + (if (Modifier.isStatic(it.field.modifiers)) "S" else "I") + it.field.descriptor
            }
        }.map { FieldAccess(FieldRef(it.substring(2), it[1] == 'S'), Access.valueOf(it.take(1))) }
    }

    fun getMethodInstance(loader: ClassLoader) = signature.getMethodInstance(loader, Modifier.isStatic(modifiers))
    fun getConstructorInstance(loader: ClassLoader) = signature.getConstructorInstance(loader)
    fun getClassInstance(loader: ClassLoader) = loader.loadClass(className)

    data class FieldAccess(val field: FieldRef, val usingType: Access)
    enum class Access {
        R, W;
        fun isRead() = this == R
        fun isWrite() = this == W
    }
}

internal class FieldRef(val descriptor: String, private val static: Boolean) {
    private val signature = DexField(descriptor)
    val className get() = signature.className
    val typeName get() = signature.typeName
    val name get() = signature.name
    fun getFieldInstance(loader: ClassLoader) = signature.getFieldInstance(loader, static)
}
