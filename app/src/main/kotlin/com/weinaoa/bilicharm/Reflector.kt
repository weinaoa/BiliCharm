/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.lang.reflect.*
import java.util.*

/**

 * Ordinary Java reflection for the verified host signatures; independent of legacy APIs.

 */
class Reflector {
    constructor() {

    }

    /** UI-thread cache scoped to one host screen. Only no-argument instance methods
     * have a fixed lookup signature independent of the values passed by the caller. */
    internal class GetterCache {
        private val methods = mutableMapOf<Pair<Class<*>, String>, Method?>()

        fun read(target: Any?, name: String): Any? {
            val type = target?.javaClass ?: return null
            val key = type to name
            if (key !in methods) {
                methods[key] = try {
                    method(type, name, false, emptyArray())
                } catch (_: NoSuchMethodException) {
                    null
                }
            }
            val getter = methods[key] ?: throw NoSuchMethodException("${type.name}.$name")
            return getter.invoke(target)
        }
    }

    companion object {
        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun findAndHookMethod(type: Class<*>, name: String, vararg signature: Any?): MethodHook.Unhook {
            val callback = signature.lastOrNull() as? MethodHook
            if ((((signature)!!.size == 0) || !(callback != null))) {
                throw IllegalArgumentException("Missing hook callback")
            }
            val parameters = Array((signature)!!.size - 1) { signature[it] as Class<*> }
            run {
                var i: Int = 0
                while ((i < parameters.size)) {
                    parameters[i] = ((signature)!![i] as Class<*>)
                    i++
                }
            }
            var method: Method = type.getDeclaredMethod(name, *parameters)
            method.setAccessible(true)
            return HookRuntime.hookMethod(method, callback)
        }

        @JvmStatic @Throws(NoSuchFieldException::class)
        fun findField(type: Class<*>, name: String): Field {
            run {
                var current: Class<*>? = type
                while ((current != null)) {
                    try {
                        var field: Field = current.getDeclaredField(name)
                        field.setAccessible(true)
                        return field
                    } catch (ignored: NoSuchFieldException) {

                    }
                    current = current!!.getSuperclass()
                }
            }
            throw NoSuchFieldException(((type.getName() + ".") + name))
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun getObjectField(target: Any?, name: String): Any? {
            return findField((target)!!.javaClass, name).get(target)
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun getIntField(target: Any?, name: String): Int {
            return findField((target)!!.javaClass, name).getInt(target)
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun callMethod(target: Any?, name: String, vararg args: Any?): Any? {
            return method((target)!!.javaClass, name, false, args).invoke(target, *args)
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun callStaticMethod(type: Class<*>, name: String, vararg args: Any?): Any? {
            return method(type, name, true, args).invoke(null, *args)
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun newInstance(type: Class<*>, vararg args: Any?): Any? {
            var best: Constructor<*>? = null
            var bestScore: Int = Integer.MAX_VALUE
            for (constructor in type.getDeclaredConstructors()) {

                var score: Int = score(constructor.getParameterTypes(), args)
                if ((score < bestScore)) {
                    best = constructor
                    bestScore = score
                }
            }
            if ((best == null)) {
                throw NoSuchMethodException((type.getName() + " constructor"))
            }
            (best)!!.setAccessible(true)
            return (best)!!.newInstance(*args)
        }

        @JvmStatic @Throws(NoSuchMethodException::class)
        private fun method(type: Class<*>, name: String, isStatic: Boolean, args: Array<out Any?>): Method {
            var best: Method? = null
            var bestScore: Int = Integer.MAX_VALUE
            var seen: MutableSet<String> = HashSet()
            var candidates: MutableList<Method> = ArrayList()
            run {
                var current: Class<*>? = type
                while ((current != null)) {
                    candidates.addAll(current.declaredMethods.asList())
                    current = current!!.getSuperclass()
                }
            }
            candidates.addAll(type.methods.asList())
            for (method in candidates) {

                if (((!method.getName().equals(name) || (Modifier.isStatic(method.getModifiers()) != isStatic)) || !seen.add((method.getName() + Arrays.toString(method.getParameterTypes()))))) {
                    continue
                }
                var score: Int = score(method.getParameterTypes(), args)
                if ((score < bestScore)) {
                    best = method
                    bestScore = score
                }
            }
            if ((best == null)) {
                throw NoSuchMethodException(((type.getName() + ".") + name))
            }
            (best)!!.setAccessible(true)
            return best
        }

        @JvmStatic private fun score(types: Array<Class<*>>, args: Array<out Any?>): Int {
            if ((types.size != (args)!!.size)) {
                return Integer.MAX_VALUE
            }
            var total: Int = 0
            run {
                var i: Int = 0
                while ((i < types.size)) {
                    var target: Class<*> = types[i]
                    var arg: Any? = (args)!![i]
                    if ((arg == null)) {
                        if ((target)!!.isPrimitive()) {
                            return Integer.MAX_VALUE
                        }
                        total += 20
                        i++
                        continue
                    }
                    var source: Class<*> = (arg)!!.javaClass
                    if ((target)!!.isPrimitive()) {
                        var boxed: Class<*> = box(target)
                        if ((boxed === source)) {
                            i++
                            continue
                        }
                        var widening: Int = widening(source, target)
                        if ((widening < 0)) {
                            return Integer.MAX_VALUE
                        }
                        total += widening
                        i++
                        continue
                    }
                    if ((target === source)) {
                        i++
                        continue
                    }
                    if (!(target)!!.isAssignableFrom(source)) {
                        return Integer.MAX_VALUE
                    }
                    var distance: Int = 1
                    run {
                        var c: Class<*>? = source.getSuperclass()
                        while (((c != null) && (c !== target))) {
                            distance++
                            c = c.getSuperclass()
                        }
                    }
                    total += (if ((target)!!.isInterface()) 2 else distance)
                    i++
                }
            }
            return total
        }

        @JvmStatic private fun box(type: Class<*>): Class<*> {
            if ((type === Boolean::class.javaPrimitiveType!!)) {
                return Boolean::class.javaObjectType
            }
            if ((type === Byte::class.javaPrimitiveType!!)) {
                return Byte::class.javaObjectType
            }
            if ((type === Short::class.javaPrimitiveType!!)) {
                return Short::class.javaObjectType
            }
            if ((type === Char::class.javaPrimitiveType!!)) {
                return Char::class.javaObjectType
            }
            if ((type === Int::class.javaPrimitiveType!!)) {
                return Int::class.javaObjectType
            }
            if ((type === Long::class.javaPrimitiveType!!)) {
                return Long::class.javaObjectType
            }
            if ((type === Float::class.javaPrimitiveType!!)) {
                return Float::class.javaObjectType
            }
            return Double::class.javaObjectType
        }

        @JvmStatic private fun widening(source: Class<*>, target: Class<*>): Int {
            var allowed: String = (if ((source === Byte::class.javaObjectType)) "short,int,long,float,double" else (if (((source === Short::class.javaObjectType) || (source === Char::class.javaObjectType))) "int,long,float,double" else (if ((source === Int::class.javaObjectType)) "long,float,double" else (if ((source === Long::class.javaObjectType)) "float,double" else (if ((source === Float::class.javaObjectType)) "double" else "")))))
            var names: Array<String> = allowed.split(',').toTypedArray()
            run {
                var i: Int = 0
                while ((i < names.size)) {
                    if ((target)!!.getName().equals(names[i])) {
                        return (i + 1)
                    }
                    i++
                }
            }
            return -1
        }
    }
}
