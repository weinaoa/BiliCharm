package com.weinaoa.bilicharm

import android.content.Context
import org.json.JSONObject
import java.io.*
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.net.*
import java.util.*
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.MethodData

/**

 * Manual like-report only. Credentials stay in the host process and are never persisted.

 */
class LiveMedalApi {
    data class Account(val uid: Long, val cookie: String, val csrf: String) {
        fun uid(): Long = uid

        fun cookie(): String = cookie

        fun csrf(): String = csrf
    }

    data class Target(val room: Long, val anchor: Long, val uid: Long) {
        fun room(): Long = room

        fun anchor(): Long = anchor

        fun uid(): Long = uid
    }

    class ApiFailure : IOException {
        @JvmField var code: Int = 0

        constructor(code: Int) : super((if ((code == -352)) "请求被 B 站风控拒绝（-352），请稍后重试" else (("直播接口拒绝请求（code " + code) + "）"))) {

            this.code = code
        }
    }

    companion object {
        @JvmStatic @Throws(Exception::class)
        fun account(c: Context): Account {
            var type: Class<*> = Class.forName("com.bilibili.lib.accounts.BiliAccounts", false, c.getClassLoader())
            var accounts: Any? = Reflector.callStaticMethod(type, "get", c)
            if (!true.equals(Reflector.callMethod(accounts, "isLogin"))) {
                throw IOException("请先登录 B 站")
            }
            var uid: Long = ((Reflector.callMethod(accounts, "mid") as Number)).toLong()
            var info: Any? = Reflector.callMethod(accounts, "getAccountCookie")
            if ((info == null)) {
                throw IOException("登录状态不可用，请重新登录")
            }
            var cookies: MutableMap<String, String> = HashMap()
            for (bean in (Reflector.getObjectField(info, "cookies") as Iterable<*>)) {

                var name: String = (Reflector.getObjectField(bean, "name") as String)
                if ((!name.equals("SESSDATA") && !name.equals("bili_jct"))) {
                    continue
                }
                var value: String = (Reflector.getObjectField(bean, "value") as String)
                if (((((value == null) || value.contains(";")) || value.contains("\r")) || value.contains("\n"))) {
                    throw IOException("登录状态格式异常")
                }
                cookies.put(name, value)
            }
            if ((((uid <= 0) || cookies.getOrDefault("SESSDATA", "").isEmpty()) || cookies.getOrDefault("bili_jct", "").isEmpty())) {
                throw IOException("缺少网页登录状态，请重新登录 B 站")
            }
            return Account(uid, ((((("SESSDATA=" + cookies.get("SESSDATA")) + "; bili_jct=") + cookies.get("bili_jct")!!) + "; DedeUserID=") + uid), cookies.get("bili_jct")!!)
        }

        @JvmStatic @Throws(Exception::class)
        fun prepare(account: Account, room: Long): Target {
            if ((room <= 0)) {
                throw IOException("未识别当前直播间")
            }
            return parse(request(("/xlive/web-room/v1/index/getInfoByUser?room_id=" + room), account), room, account.uid)
        }

        @JvmStatic @Throws(Exception::class)
        fun parse(data: JSONObject, room: Long, uid: Long): Target {
            val medal: JSONObject? = data.optJSONObject("medal")
            if (((medal == null) || ((((medal.optJSONObject("lookup_v2") == null) && (medal.optJSONObject("lookup") == null)) && (medal.optLong("target_id", 0) <= 0))))) {
                throw IOException("尚未获得当前直播间的粉丝勋章")
            }
            var anchor: Long = number(medal.optJSONObject("up_medal"), "uid")
            if ((anchor <= 0)) {
                anchor = number(medal.optJSONObject("lookup_v2"), "ruid")
            }
            if ((anchor <= 0)) {
                anchor = number(data.optJSONObject("anchor_info"), "uid")
            }
            if ((anchor <= 0)) {
                anchor = number(data.optJSONObject("room_info"), "uid")
            }
            if ((((anchor <= 0) || (room <= 0)) || (uid <= 0))) {
                throw IOException("未获取到当前直播间的主播信息")
            }
            return Target(room, anchor, uid)
        }

        @JvmStatic private fun number(value: JSONObject?, key: String): Long {
            return (if ((value == null)) 0 else (value)!!.optLong(key, 0))
        }

        @JvmStatic @Throws(IOException::class)
        fun validate(account: Account, target: Target, count: Int) {
            if ((((count < 1) || (count > 3000)) || (account.uid != target.uid))) {
                throw IOException("点赞参数或登录账号已改变")
            }
        }

        private data class LikeService(
            val holder: Constructor<*>,
            val getApiService: Method,
            val report: Method,
            val parameterKeys: List<String>,
        )

        private const val HOLDER_TYPE =
            "com.bilibili.bililive.infra.network.holder.BaseApiServiceHolder"
        private const val REPORT_PATH = "/xlive/app-ucenter/v1/like_info_v3/like/likeReportV3"
        private var likeService: LikeService? = null

        internal fun bind(dex: HostDex) {
            likeService = runCatching {
                val (endpoint, holder) = findRoomLikeService(dex)
                val report = endpoint.getMethodInstance(dex.loader)
                check(report.declaringClass.isInterface)
                val keys = report.parameterAnnotations.map { annotations ->
                    val query = annotations.single { it.annotationClass.java.name == "retrofit2.http.Query" }
                    query.annotationClass.java.getMethod("value").invoke(query) as String
                }
                val types = mapOf("room_id" to Long::class.javaPrimitiveType, "anchor_id" to Long::class.javaPrimitiveType,
                    "uid" to Long::class.javaPrimitiveType, "click_time" to Int::class.javaPrimitiveType)
                check(keys.size == types.size && keys.toSet() == types.keys &&
                    report.parameterTypes.toList() == keys.map(types::getValue)) { "Unexpected live like parameters" }

                val getter = dex.method("live like service lazy accessor") {
                    matcher {
                        declaredClass(HOLDER_TYPE); paramCount(0); returnType("java.lang.Object")
                        addInvoke {
                            declaredClass("kotlin.Lazy"); name("getValue")
                            paramCount(0); returnType("java.lang.Object")
                        }
                    }
                }.getMethodInstance(dex.loader).apply { isAccessible = true }
                check(!Modifier.isStatic(getter.modifiers) &&
                    getter.declaringClass.isAssignableFrom(holder.declaringClass))
                LikeService(holder, getter, report, keys)
            }.onSuccess { HookRuntime.log("LIVE_MEDAL_SERVICE_READY") }
                .onFailure { HookRuntime.log("LIVE_MEDAL_SERVICE_UNAVAILABLE: $it") }.getOrNull()
        }

        private fun findRoomLikeService(dex: HostDex): Pair<MethodData, Constructor<*>> {
            val endpoints = linkedMapOf<String, MethodData>()
            val holders = mutableMapOf<String, MutableSet<Constructor<*>>>()
            dex.each { reader ->
                reader.findMethod {
                    matcher {
                        returnType("com.bilibili.okretro.call.BiliCall")
                        addAnnotation {
                            type("retrofit2.http.POST")
                            addElement { name("value"); value { stringValue(REPORT_PATH, StringMatchType.Equals) } }
                        }
                    }
                }.associateByTo(endpoints) { it.descriptor }
                for (candidate in reader.findClass { matcher { superClass(HOLDER_TYPE) } }) {
                    val binding = runCatching {
                        val type = candidate.getInstance(dex.loader)
                        val generic = type.genericSuperclass as? ParameterizedType
                        val service = generic?.actualTypeArguments?.singleOrNull() as? Class<*>
                        if (service?.isInterface != true || Modifier.isAbstract(type.modifiers)) null
                        else service.name to type.getDeclaredConstructor().apply { isAccessible = true }
                    }.getOrNull() ?: continue
                    holders.getOrPut(binding.first) { linkedSetOf() }.add(binding.second)
                }
            }
            // Search results may use the same route as the room's double-tap handler.
            val matches = endpoints.values.flatMap { endpoint ->
                val callerTypes = endpoint.callers.mapTo(mutableSetOf()) { it.className }
                val calledInRoom = callerTypes.any { it.startsWith("com.bilibili.bililive.room.") }
                holders[endpoint.className].orEmpty().filter { holder ->
                    calledInRoom || holder.declaringClass.name in callerTypes
                }.map { holder -> endpoint to holder }
            }
            return matches.singleOrNull()
                ?: throw NoSuchMethodException("live room like service: ${matches.size} candidates for ${endpoints.size} endpoints")
        }

        @JvmStatic @Throws(Exception::class)
        fun like(account: Account, target: Target, count: Int) {
            validate(account, target, count)
            val binding = likeService ?: throw IOException("当前 B 站版本未匹配到直播点赞接口")
            val service = binding.getApiService.invoke(binding.holder.newInstance())
            check(binding.report.declaringClass.isInstance(service))
            val values = mapOf<String, Any>("room_id" to target.room, "anchor_id" to target.anchor,
                "uid" to account.uid, "click_time" to count)
            val call = binding.report.invoke(service, *binding.parameterKeys.map(values::getValue).toTypedArray())
            var response: Any? = Reflector.callMethod(call, "execute")
            if (!true.equals(Reflector.callMethod(response, "isSuccessful"))) {
                val httpCode = Reflector.callMethod(response, "code") as Number
                throw IOException("直播点赞接口返回 HTTP ${httpCode.toInt()}")
            }
            var body: Any? = Reflector.callMethod(response, "body")
            if ((body == null)) {
                throw IOException("直播接口返回为空")
            }
            var code: Int = Reflector.getIntField(body, "code")
            if ((code != 0)) {
                throw ApiFailure(code)
            }
        }

        @JvmStatic @Throws(Exception::class)
        private fun request(path: String, account: Account): JSONObject {
            var connection: HttpURLConnection = (URL(("https://api.live.bilibili.com" + path)).openConnection() as HttpURLConnection)
            try {
                connection.setInstanceFollowRedirects(false)
                connection.setConnectTimeout(10000)
                connection.setReadTimeout(10000)
                connection.setRequestProperty("Cookie", account.cookie)
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
                connection.setRequestProperty("Referer", "https://live.bilibili.com/")
                if ((connection.getResponseCode() != 200)) {
                    throw IOException((("直播接口暂不可用（HTTP " + connection.getResponseCode()) + "）"))
                }
                var bytes: ByteArrayOutputStream = ByteArrayOutputStream()
                connection.getInputStream().use { `in` ->
                    run {
                        var buffer: ByteArray = ByteArray(4096)
                        var size: Int = 0
                        while (true) {
                            size = `in`.read(buffer)
                        if (size == -1) break
                        bytes.write(buffer, 0, size)
                            if ((bytes.size() > (1024 * 1024))) {
                                throw IOException("直播接口响应过大")
                            }
                        }
                    }
                }
                var json: JSONObject = JSONObject(bytes.toString("UTF-8"))
                if ((!json.has("code") || (json.getInt("code") != 0))) {
                    throw IOException((("直播接口拒绝请求（code " + json.optInt("code", -1)) + "）"))
                }
                val data: JSONObject? = json.optJSONObject("data")
                return (if ((data == null)) JSONObject() else data)
            } finally {
                connection.disconnect()
            }
        }
    }
}
