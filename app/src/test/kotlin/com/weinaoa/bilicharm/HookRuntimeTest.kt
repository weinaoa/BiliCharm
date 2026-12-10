/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

object HookRuntimeTest {
    class Touch(val action: String)

    class Detector {
        var received: Touch? = null
        fun touch(event: Touch): Boolean { received = event; return true }
        fun combine(value: Long, count: Int): Long = value + count
        fun array(values: Array<String>): String = values.joinToString(",")
        fun empty(): Int = 7
        fun fail(): Nothing = throw IllegalStateException("native failure")
    }

    class Invoker : XposedInterface.Invoker<Invoker, Method> {
        lateinit var method: Method
        var type: XposedInterface.Invoker.Type? = null
        var received: Array<out Any?> = emptyArray()

        override fun setType(type: XposedInterface.Invoker.Type): Invoker {
            this.type = type
            return this
        }

        override fun invoke(receiver: Any?, vararg args: Any?): Any? {
            received = args
            return method.invoke(receiver, *args)
        }

        override fun invokeSpecial(receiver: Any, vararg args: Any?): Any? =
            throw AssertionError("Unexpected special invocation")
    }

    @JvmStatic fun main(args: Array<String>) {
        val invoker = Invoker()
        val framework = Proxy.newProxyInstance(XposedInterface::class.java.classLoader,
            arrayOf(XposedInterface::class.java)) { _, method, values ->
            check(method.name == "getInvoker") { "Unexpected framework method: ${method.name}" }
            invoker.method = values!![0] as Method
            invoker
        } as XposedInterface
        HookRuntime.initialize(framework)

        val detector = Detector()
        val touch = Detector::class.java.getMethod("touch", Touch::class.java)
        val cancel = Touch("cancel")
        check(HookRuntime.invokeOriginalMethod(touch, detector, arrayOf(cancel)) == true)
        check(detector.received === cancel && invoker.received.single() === cancel)
        check(invoker.type === XposedInterface.Invoker.Type.ORIGIN)

        val combine = Detector::class.java.getMethod("combine", Long::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        check(HookRuntime.invokeOriginalMethod(combine, detector, arrayOf<Any?>(20L, 2)) == 22L)
        check(invoker.received.contentEquals(arrayOf<Any?>(20L, 2)))

        val values = arrayOf("one", "two")
        val array = Detector::class.java.getMethod("array", Array<String>::class.java)
        check(HookRuntime.invokeOriginalMethod(array, detector, arrayOf(values)) == "one,two")
        check(invoker.received.single() === values)

        val empty = Detector::class.java.getMethod("empty")
        check(HookRuntime.invokeOriginalMethod(empty, detector, emptyArray()) == 7)
        check(invoker.received.isEmpty())

        try {
            HookRuntime.invokeOriginalMethod(Detector::class.java.getMethod("fail"), detector, emptyArray())
            error("Native exception was swallowed")
        } catch (error: IllegalStateException) {
            check(error.message == "native failure")
        } catch (error: InvocationTargetException) {
            throw AssertionError("Native exception was not unwrapped", error)
        }
        println("Original method invocation: 10 checks passed")
    }
}
