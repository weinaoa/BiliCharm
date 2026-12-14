package com.weinaoa.bilicharm

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.*
import java.util.*

class ModernHookTest {
    class Chain : XposedInterface.Chain {
        @JvmField var calls: Int = 0

        @JvmField var received: Array<out Any?>? = null

        @JvmField var failure: Throwable? = null

        override fun getExecutable(): Executable {
            try {
                return ModernHookTest::class.java.getMethod("original", Int::class.javaPrimitiveType!!)
            } catch (e: Exception) {
                throw AssertionError(e)
            }
        }

        override fun getThisObject(): Any? {
            return null
        }

        override fun getArgs(): MutableList<Any?> {
            return Collections.singletonList(3)
        }

        override fun getArg(index: Int): Any? {
            return getArgs().get(index)
        }

        @Throws(Throwable::class)
        override fun proceed(): Any? {
            return proceed(arrayOf(3))
        }

        @Throws(Throwable::class)
        override fun proceed(args: Array<out Any?>): Any? {
            calls++
            received = args
            if ((failure != null)) {
                throw failure!!
            }
            return original(((args)!![0] as Int))
        }

        @Throws(Throwable::class)
        override fun proceedWith(receiver: Any): Any? {
            return proceed()
        }

        @Throws(Throwable::class)
        override fun proceedWith(receiver: Any, args: Array<out Any?>): Any? {
            return proceed(args)
        }
    }

    open class Parent {
        private var code: Int = 17

        private fun inherited(value: String): String {
            return ("parent:" + value)
        }
    }

    class Host : Parent {
        constructor() {

        }

        private fun overloaded(value: Any?): String {
            return "object"
        }

        private fun overloaded(value: String): String {
            return "string"
        }

        private fun widen(value: Long): Long {
            return (value + 1)
        }

        companion object {
            @JvmStatic private fun shared(a: Long, b: Int): Long {
                return (a + b)
            }
        }
    }

    class FakeReply {
        @JvmField var builderCalls: Int = 0

        fun getElemsList(): MutableList<Any?> {
            return Collections.singletonList(Any())
        }

        fun toBuilder(): Any? {
            builderCalls++
            throw AssertionError("Disabled pipeline must preserve native response")
        }
    }

    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(condition: Boolean, message: String) {
            checks++
            if (!condition) {
                throw AssertionError(message)
            }
        }

        @JvmStatic fun original(x: Int): Int {
            return (x * 2)
        }

        @JvmStatic @Throws(Throwable::class)
        fun main(args: Array<String>) {
            var errors: MutableList<Throwable> = ArrayList()
            var chain: Chain = Chain()
            var result: Any? = object : MethodHook() {

            }.intercept(chain, errors::add)
            check(((result)!!.equals(6) && (chain.calls == 1)), "unchanged hook proceeds once")
            check(errors.isEmpty(), "no spurious failure")
            chain = Chain()
            result = object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.args[0] = 8
                }
                override fun afterHookedMethod(p: MethodHookParam) {
                    p.setResult(((p.getResult() as Int) + 1))
                }
            }.intercept(chain, errors::add)
            check((result)!!.equals(17), "changed args and after result")
            check(((chain.calls == 1) && (chain.received!![0])!!.equals(8)), "changed args forwarded to next chain")
            chain = Chain()
            result = object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.setResult(21)
                }
                override fun afterHookedMethod(p: MethodHookParam) {
                    p.setResult(((p.getResult() as Int) + 1))
                }
            }.intercept(chain, errors::add)
            check(((chain.calls == 0) && (result)!!.equals(22)), "short circuit still runs after callback")
            chain = Chain()
            result = object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.args[0] = 9
                    p.setResult(99)
                    throw IllegalStateException()
                }
            }.intercept(chain, errors::add)
            check((((chain.calls == 1) && (chain.received!![0])!!.equals(3)) && (result)!!.equals(6)), "before failure restores native arguments and result")
            check((errors.size == 1), "before failure logged")
            chain = Chain()
            result = object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    p.setResult(99)
                    throw IllegalStateException()
                }
            }.intercept(chain, errors::add)
            check(((result)!!.equals(6) && (chain.calls == 1)), "after failure retains proceeded result")
            var nativeFailure: IllegalArgumentException = IllegalArgumentException("native")
            chain = Chain()
            chain.failure = nativeFailure
            try {
                object : MethodHook() {

                }.intercept(chain, errors::add)
                throw AssertionError("Native failure swallowed")
            } catch (e: IllegalArgumentException) {
                check((e == nativeFailure), "native exception preserved")
            }
            chain = Chain()
            chain.failure = nativeFailure
            result = object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    if (p.hasThrowable()) {
                        p.setResult(44)
                    }
                }
            }.intercept(chain, errors::add)
            check((result)!!.equals(44), "after callback may handle native failure")
            chain = Chain()
            chain.failure = nativeFailure
            try {
                object : MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        p.setResult(99)
                        throw IllegalStateException()
                    }
                }.intercept(chain, errors::add)
                throw AssertionError()
            } catch (e: IllegalArgumentException) {
                check((e == nativeFailure), "after failure retains native throwable")
            }
            var host: Host = (Reflector.newInstance(Host::class.java) as Host)
            val getters = Reflector.GetterCache()
            val items = arrayListOf(1)
            check(getters.read(items, "size") == 1, "inherited getter")
            items.add(2)
            check(getters.read(items, "size") == 2, "cached getter reads current state")
            check(getters.read(arrayListOf<Int>(), "size") == 0, "getter uses current receiver")
            check(getters.read(hashSetOf(1), "size") == 1, "getter is scoped by runtime class")
            repeat(2) {
                check(runCatching { getters.read(host, "widen") }.exceptionOrNull() is NoSuchMethodException,
                    "getter cannot match a method requiring arguments")
            }
            check((Reflector.getIntField(host, "code") == 17), "inherited private field")
            check(Reflector.callMethod(host, "inherited", "x")!!.equals("parent:x"), "inherited private method")
            check(Reflector.callMethod(host, "overloaded", "x")!!.equals("string"), "exact overload wins")
            check(Reflector.callMethod(host, "overloaded", Any())!!.equals("object"), "assignable overload")
            check(Reflector.callMethod(host, "widen", 2)!!.equals(3L), "safe primitive widening")
            check(Reflector.callStaticMethod(Host::class.java, "shared", 4L, 2)!!.equals(6L), "static long and int parameters")
            try {
                Reflector.callMethod(host, "widen", 2.5)
                throw AssertionError("Unsafe narrowing accepted")
            } catch (expected: NoSuchMethodException) {
                check(true, "unsafe primitive narrowing rejected")
            }
            var off: Config = Config().with("ENABLED", false).with("DANMAKU_AIRBORNE", false)
            var reply: FakeReply = FakeReply()
            check((ProtoAdapter.transformReply(reply, Merger.Options(off)) == reply), "merge disabled returns original protobuf identity")
            check((reply.builderCalls == 0), "merge disabled never rebuilds protobuf")
            check((AirborneHook.decorate(reply, off) == reply), "airborne disabled returns original reply identity")
            check((reply.builderCalls == 0), "airborne disabled never rebuilds protobuf")
            System.out.println(("Modern API / reflection / disabled pipeline tests passed: " + checks))
        }
    }
}
