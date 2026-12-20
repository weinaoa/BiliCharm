package com.weinaoa.bilicharm

import android.content.Context
import android.os.*
import android.widget.Toast
import java.lang.reflect.Method
import java.util.*
import java.util.function.Supplier

/**

 * 8.95: native danmaku selection and native seek; ordinary comments only.

 */
class AirborneHook {
    companion object {
        @Volatile @JvmField var lastTrace: String = "尚未点击空降弹幕"

        private val targets: MutableMap<String, Int> = Collections.synchronizedMap(object : LinkedHashMap<String, Int>(256, 0.75F, true) {
            override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Int>): Boolean {
                return (size > 30000)
            }
        })

        @JvmStatic private fun enabled(config: Config): Boolean {
            return config.b("DANMAKU_AIRBORNE")
        }

        @JvmStatic fun onConfigChanged(config: Config) {
            if (!enabled(config)) {
                targets.clear()
            }
        }

        @JvmStatic @Throws(Exception::class)
        fun decorate(reply: Any?, config: Config): Any? {
            if (!enabled(config)) {
                return reply
            }
            var items: MutableList<*> = ((reply)!!.javaClass.getMethod("getElemsList").invoke(reply) as MutableList<*>)
            if ((items.isEmpty() || (items.size > 30000))) {
                return reply
            }
            var type: Class<*> = (items.get(0))!!.javaClass
            var mode: Method = type.getMethod("getMode")
            var content: Method = type.getMethod("getContent")
            var updated: MutableList<Any?> = ArrayList()
            var changed: Boolean = false
            for (item in items) {

                var next: Any? = item
                var value: Int = (mode.invoke(item) as Int)
                if (((((value == 1) || (value == 4)) || (value == 5)) || (value == 6))) {
                    var text: String = (content.invoke(item) as String)
                    var match: AirborneTime.Match? = AirborneTime.find(text)
                    if ((match != null)) {
                        var id: String = (type.getMethod("getIdStr").invoke(item) as String)
                        if (id.isEmpty()) {
                            id = java.lang.String.valueOf(type.getMethod("getId").invoke(item))
                        }
                        if (!id.equals("0")) {
                            targets.put(id, (match)!!.seconds())
                        }
                        var builder: Any? = type.getMethod("toBuilder").invoke(item)
                        (builder)!!.javaClass.getMethod("setContent", String::class.java).invoke(builder, AirborneTime.underline(text, match))
                        next = (builder)!!.javaClass.getMethod("build").invoke(builder)
                        changed = true
                    }
                }
                updated.add(next)
            }
            if (!changed) {
                return reply
            }
            var builder: Any? = (reply)!!.javaClass.getMethod("toBuilder").invoke(reply)
            (builder)!!.javaClass.getMethod("clearElems").invoke(builder)
            (builder)!!.javaClass.getMethod("addAllElems", Iterable::class.java).invoke(builder, updated)
            return (builder)!!.javaClass.getMethod("build").invoke(builder)
        }

        @JvmStatic @Throws(Exception::class)
        internal fun install(dex: HostDex, settings: Supplier<Config>) {
            val entry = dex.method("danmaku event report") {
                matcher {
                    paramTypes("tv.danmaku.biliplayerv2.service.interact.biz.chronos.chronosrpc.methods.receive.EventReport\$Request", "kotlin.jvm.functions.Function2")
                    returnType("void")
                    usingStrings("status_code", "total_time", "group_key")
                }
            }
            val receive = entry.getMethodInstance(dex.loader)
            val container = dex.loader.loadClass("tv.danmaku.biliplayerv2.PlayerContainer")
            val getters = entry.invokes.distinctBy { it.descriptor }.filter { it.paramCount == 0 }
            val direct = getters.filter { it.returnTypeName == container.name }
            // Newer Chronos receives an interaction service instead of the container.
            // Verify its bind contract and the field used by its seek implementation.
            val getter = if (direct.isNotEmpty()) direct.single() else getters.single { call ->
                val owner = dex.loader.loadClass(call.className)
                owner.isAssignableFrom(receive.declaringClass) && owner.declaredMethods.any {
                    it.name == "onBindPlayerContainer" && it.parameterTypes.singleOrNull()?.name == call.returnTypeName
                }
            }
            val playerGetter = getter.getMethodInstance(dex.loader).apply { isAccessible = true }
            require(playerGetter.declaringClass.isAssignableFrom(receive.declaringClass))
            val delegate = if (playerGetter.returnType == container) null else {
                val service = playerGetter.returnType
                require(service.isInterface)
                service.getMethod("seekTo", Int::class.javaPrimitiveType)
                val seek = dex.method("Chronos delegated player seek") {
                    matcher {
                        declaredClass { addInterface { className(service.name) } }
                        name("seekTo"); paramTypes("int"); returnType("void")
                        addInvoke { name("getPlayerCoreService"); paramTypes() }
                        addInvoke { name("seekTo"); paramTypes("int"); returnType("void") }
                    }
                }
                seek.usingFields.filter { it.usingType.isRead() && it.field.typeName == container.name &&
                    it.field.className == seek.className }.map { it.field }.distinctBy { it.descriptor }
                    .single().getFieldInstance(dex.loader).apply { isAccessible = true }
            }
            HookRuntime.hookMethod(receive, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if ((!enabled(settings.get()) || (param.args[0] == null))) {
                        return
                    }
                    try {
                        var req: Any? = param.args[0]
                        if (!"player.player.dm-menu.0.player".equals(Reflector.callMethod(req, "getName"))) {
                            return
                        }
                        var args: MutableMap<*, *> = (Reflector.callMethod(req, "getExtendsArgs") as MutableMap<*, *>)
                        if ((args == null)) {
                            return
                        }
                        var id: Any? = args.get("dmid")
                        var key: String = (if (id is Number) java.lang.String.valueOf(((id as Number)).toLong()) else java.lang.String.valueOf(id))
                        var seconds: Int? = targets.get(key)
                        if ((seconds == null)) {
                            return
                        }
                        val source = playerGetter.invoke(param.thisObject) ?: return
                        val player = if (delegate == null) source else {
                            if (!delegate.declaringClass.isInstance(source)) return
                            delegate.get(source) ?: return
                        }
                        var core: Any? = Reflector.callMethod(player, "getPlayerCoreService")
                        var duration: Int = ((Reflector.callMethod(core, "getDuration") as Number)).toInt()
                        var target: Int = (seconds * 1000)
                        if (((duration <= 0) || (target >= duration))) {
                            return
                        }
                        var control: Any? = Reflector.callMethod(player, "getControlContainerService")
                        if (!true.equals(Reflector.callMethod(control, "isControllerEnable"))) {
                            return
                        }
                        var context: Context = (Reflector.callMethod(player, "getContext") as Context)
                        var jump: Runnable = Runnable(lambda@ { try {
                                if (!enabled(settings.get())) {
                                    return@lambda
                                }
                                Reflector.callMethod(core, "seekTo", target)
                                FeatureProbe.SEEK.applied()
                                lastTrace = (("已请求空降到 " + seconds) + " 秒")
                                android.util.Log.i("BiliCharmAirborne", lastTrace)
                                Toast.makeText(context, ("空降到 " + String.format(Locale.ROOT, "%d:%02d", (seconds / 60), (seconds % 60))), Toast.LENGTH_SHORT).show()
                            } catch (e: Throwable) {
                                lastTrace = "空降接口调用失败"
                                FeatureProbe.SEEK.failed("跳转失败")
                                android.util.Log.i("BiliCharmAirborne", lastTrace)
                            } })
                        if ((Looper.myLooper() == Looper.getMainLooper())) {
                            jump.run()
                        } else {
                            Handler(Looper.getMainLooper()).post(jump)
                        }
                    } catch (e: Throwable) {
                        lastTrace = ("空降接口未匹配：" + e.javaClass.getSimpleName())
                        android.util.Log.i("BiliCharmAirborne", lastTrace)
                    }
                }
            })
            HookRuntime.log("AIRBORNE_READY delegated=${delegate != null}")
        }
    }
}
