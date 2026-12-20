// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.io.File
import java.nio.file.Files

object DexIndexTest {
    @JvmField val token = 9
    @JvmStatic fun example(value: String): Int = value.length

    @JvmStatic fun main(args: Array<String>) {
        val dir = Files.createTempDirectory("bilicharm-index").toFile()
        try {
            val apk = File(dir, "host.apk").apply { writeText("host") }
            val split = File(dir, "split.apk").apply { writeText("feature") }
            val file = File(dir, "cache")
            fun identity() = DexIndex.identity("main:1", listOf(apk, split))
            val key = identity()
            val owner = "Lcom/weinaoa/bilicharm/DexIndexTest;"
            val method = "$owner->example(Ljava/lang/String;)I"
            val field = "$owner->token:I"
            val loader = checkNotNull(javaClass.classLoader)
            val index = DexIndex(file, key)
            check(!index.restored)
            fun row(name: String, vararg values: String) {
                index.lookup("0:$name") { values.toList() }
            }
            row("method:root", method)
            row("method:absent")
            row("method:ambiguous", method, method)
            row("class:owner", owner)
            row("flags:$method", "9")
            row("calls:$method", method, method)
            row("callers:$method", method)
            row("fields:$method", "RS$field", "WS$field")
            row("strings:$method", "中文", "hello")
            row("ops:$method", "iget", "return")
            index.lookup("1:method:root") { emptyList() }
            index.save()

            val warm = DexIndex(file, key)
            check(warm.restored)
            DexReader(0, warm) { error("warm launch opened DexKit") }.use { reader ->
                val target = reader.findMethod("root") { error("rebuilt matcher") }.single()
                check(target.paramTypeNames == listOf("java.lang.String"))
                check(target.returnTypeName == "int")
                check(target.getMethodInstance(loader).invoke(null, "abc") == 3)
                check(target.invokes.map { it.descriptor } == listOf(method, method))
                check(target.callers.single().name == "example")
                check(target.usingFields.first().usingType.isRead())
                check(target.usingFields.last().usingType.isWrite())
                check(target.usingFields.first().field.getFieldInstance(loader).getInt(null) == token)
                check(target.usingStrings.first() == "中文")
                check(target.opNames.last() == "return")
                check(reader.findMethod("absent") {}.isEmpty())
                check(reader.findMethod("ambiguous") {}.size == 2)
                check(reader.findClass("owner") {}.single().getInstance(loader) == javaClass)
            }
            DexReader(1, warm) { error("opened split") }.use { check(it.findMethod("root") {}.isEmpty()) }
            check(warm.misses == 0 && warm.hits > 0)
            check(!DexIndex(file, key + "new version").restored)
            split.appendText("updated")
            check(!DexIndex(file, identity()).restored)
            val bytes = file.readBytes()
            file.writeBytes(bytes.copyOf(bytes.size - 1))
            check(!DexIndex(file, key).restored)
            bytes[10] = (bytes[10].toInt() xor 1).toByte()
            file.writeBytes(bytes)
            check(!DexIndex(file, key).restored)
            index.save()
            val partial = DexIndex(file, key)
            check(partial.restored)
            check(runCatching { partial.lookup("broken") { error("scan failed") } }.isFailure)
            partial.save()
            check(!DexIndex(file, key).restored)
        } finally {
            dir.deleteRecursively()
        }
    }
}
