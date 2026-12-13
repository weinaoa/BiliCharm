package com.weinaoa.bilicharm.checks

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import android.util.Log
import org.json.JSONArray
import java.util.Collections

/** Exercises real protobuf types from the installed host using synthetic responses. */
class HostPipelineChecks : Instrumentation() {
    private var checks = 0
    private lateinit var configType: Class<*>
    private lateinit var optionsType: Class<*>
    private lateinit var adapter: Class<*>
    private lateinit var elementType: Class<*>
    private lateinit var replyType: Class<*>

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            verifyPipeline()
            result.putString("result", "PASS $checks installed-host protobuf pipeline checks; synthetic data only")
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            result.putString("error", Log.getStackTraceString(failure))
            finish(1, result)
        }
    }

    private fun verifyPipeline() {
        val flags = Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
        val module = context.createPackageContext("com.weinaoa.bilicharm", flags).classLoader
        val host = context.createPackageContext("tv.danmaku.bili", flags).classLoader
        configType = module.loadClass("com.weinaoa.bilicharm.Config")
        optionsType = module.loadClass("com.weinaoa.bilicharm.Merger\$Options")
        adapter = module.loadClass("com.weinaoa.bilicharm.ProtoAdapter")
        elementType = host.loadClass("com.bapis.bilibili.community.service.dm.v1.DanmakuElem")
        replyType = host.loadClass("com.bapis.bilibili.community.service.dm.v1.DmSegMobileReply")

        val defaults = configType.getConstructor().newInstance()
        val merging = setting(setting(defaults, "ENABLED", true), "TRIM_ENDING", true)
        val enabled = setting(setting(merging, "DANMU_MARK", "suffix"), "REPORT_DETAILS", true)
        val original = reply(listOf(item(101, 1000, 1, "好看！"), item(102, 2000, 1, "好看"), item(103, 3000, 1, "另一条")))
        val originalBytes = get(original, "toByteArray") as ByteArray
        val report = process(original, enabled)
        val merged = items(get(report, "reply"))
        verify(merged.size == 2, "Real protobuf response merges repeated comments")
        verify("(2)" in get(merged[0], "getContent").toString(), "Count marker reaches protobuf text")
        verify(get(merged[0], "getColor") == 0x123456, "Unrelated color metadata is preserved")
        verify(originalBytes.contentEquals(get(original, "toByteArray") as ByteArray), "Original protobuf is unchanged")
        verify(get(report, "details").toString().isNotEmpty(), "Synthetic merge details recorded when enabled")
        verify(get(process(original, defaults), "reply") === original, "Disabled processing returns original response")
        val basicReport = process(original, setting(enabled, "REPORT_DETAILS", false))
        verify(get(basicReport, "details").toString().isEmpty(), "Detail recording opt-out")

        val filtered = setting(setting(enabled, "WHITELIST", "好看"), "BLACKLIST", "literal:好看")
        verify(items(get(process(original, filtered), "reply")).size == 1, "Blacklist takes precedence over whitelist")
        val fixed = reply(listOf(item(104, 1000, 4, "保留底部")))
        val protectedConfig = setting(setting(enabled, "BLACKLIST", ".*"), "PROC_TYPE4", false)
        verify(items(get(process(fixed, protectedConfig), "reply")).size == 1, "Excluded bottom-fixed mode bypasses filtering")

        val advanced = """[0.25,0.5,"1-1",4,"高级文本",0,0]"""
        val advancedReply = reply(listOf(item(105, 1000, 7, advanced), item(106, 2000, 7, advanced)))
        val advancedConfig = setting(enabled, "PROC_TYPE7", true)
        val advancedItems = items(get(process(advancedReply, advancedConfig), "reply"))
        verify(advancedItems.size == 1, "Advanced-text comments merge")
        val data = JSONArray(get(advancedItems[0], "getContent").toString())
        verify(data.getDouble(0) == .25 && data.getDouble(1) == .5 && data.getInt(3) == 4 &&
            data.length() == 7, "Advanced coordinates and animation data preserved")

        val airborne = module.loadClass("com.weinaoa.bilicharm.AirborneHook")
        val decorate = airborne.getMethod("decorate", Any::class.java, configType)
        val airborneConfig = setting(defaults, "DANMAKU_AIRBORNE", true)
        val timeReply = reply(listOf(item(201, 1000, 1, "空降 1:23"), item(202, 2000, 7, advanced)))
        val decoratedItems = items(decorate.invoke(null, timeReply, airborneConfig))
        verify('\u0332' in get(decoratedItems[0], "getContent").toString(), "Timestamp is underlined in real protobuf")
        verify(get(decoratedItems[1], "getContent") == advanced, "Airborne leaves advanced mode intact")
        verify(decorate.invoke(null, timeReply, defaults) === timeReply, "Airborne disabled returns original response")
        airborne.getMethod("onConfigChanged", configType).invoke(null, defaults)
        val oversized = reply(Collections.nCopies(30001, item(301, 0, 1, "限额")))
        verify(get(process(oversized, enabled), "reply") === oversized, "Oversized response bypasses expensive processing")
    }

    private fun verify(condition: Boolean, label: String) {
        checks++
        if (!condition) throw AssertionError(label)
    }

    private fun setting(config: Any, key: String, value: Any): Any =
        configType.getMethod("with", String::class.java, Any::class.java).invoke(config, key, value)

    private fun get(receiver: Any, method: String): Any = receiver.javaClass.getMethod(method).invoke(receiver)

    private fun item(id: Long, progress: Int, mode: Int, content: String): Any {
        val builder = elementType.getMethod("newBuilder").invoke(null)
        val type = builder.javaClass
        type.getMethod("setId", Long::class.javaPrimitiveType).invoke(builder, id)
        type.getMethod("setIdStr", String::class.java).invoke(builder, id.toString())
        type.getMethod("setProgress", Int::class.javaPrimitiveType).invoke(builder, progress)
        type.getMethod("setMode", Int::class.javaPrimitiveType).invoke(builder, mode)
        type.getMethod("setContent", String::class.java).invoke(builder, content)
        type.getMethod("setFontsize", Int::class.javaPrimitiveType).invoke(builder, 25)
        type.getMethod("setColor", Int::class.javaPrimitiveType).invoke(builder, 0x123456)
        return get(builder, "build")
    }

    private fun reply(items: List<*>): Any {
        val builder = replyType.getMethod("newBuilder").invoke(null)
        builder.javaClass.getMethod("addAllElems", Iterable::class.java).invoke(builder, items)
        return get(builder, "build")
    }

    private fun items(reply: Any): List<Any> {
        @Suppress("UNCHECKED_CAST")
        return get(reply, "getElemsList") as List<Any>
    }

    private fun process(response: Any, config: Any): Any {
        val options = optionsType.getConstructor(configType).newInstance(config)
        return adapter.getMethod("process", Any::class.java, optionsType).invoke(null, response, options)
    }
}
