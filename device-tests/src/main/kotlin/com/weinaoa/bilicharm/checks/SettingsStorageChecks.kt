package com.weinaoa.bilicharm.checks

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/** Read-only checks against the installed module and Android's real JSON implementation. */
class SettingsStorageChecks : Instrumentation() {
    private var checks = 0
    private lateinit var config: Class<*>
    private lateinit var store: Class<*>
    private lateinit var defaults: Any

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            verifyStorage(result)
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            result.putString("error", Log.getStackTraceString(failure))
            finish(1, result)
        }
    }

    private fun verifyStorage(result: Bundle) {
        val flags = Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
        val loader = context.createPackageContext("com.weinaoa.bilicharm", flags).classLoader
        config = loader.loadClass("com.weinaoa.bilicharm.Config")
        store = loader.loadClass("com.weinaoa.bilicharm.SettingsStore")
        defaults = config.getConstructor().newInstance()

        roundTrip(defaults)
        val fields = config.getField("FIELDS").get(null) as List<*>
        for (field in fields.filterNotNull()) {
            val type = field.javaClass
            val key = type.getMethod("key").invoke(field) as String
            when (val value = type.getMethod("value").invoke(field)) {
                is Boolean -> roundTrip(setting(defaults, key, !value))
                is Int -> for (edge in listOf("min", "max")) {
                    roundTrip(setting(defaults, key, type.getMethod(edge).invoke(field)))
                }
            }
        }
        for (language in listOf("zh-CN", "zh-TW", "en")) {
            roundTrip(setting(defaults, "APP_LANGUAGE", language))
        }

        for (json in listOf(
            """{"ENABLED":true,"THRESHOLD":0}""",
            """{"FORCELIST":[["(好看)","$1!"]],"WHITELIST":[["literal",""]],"BLACKLIST":[[false,"广告"]]}""",
            """{"DANMU_SUBSCRIPT":false}""",
            """{"ENABLED":true,"retired_option":42}"""
        )) roundTrip(importedConfig(decode(json, defaults)))

        for (json in listOf(
            "{}", "[]", "{",
            """{"APP_LANGUAGE":"unknown"}""",
            JSONObject().put("IGNORED_UPDATE", "x".repeat(81)).toString(),
            """{"ENABLED":1}""",
            """{"ENABLED":null}""",
            """{"THRESHOLD":1.5}""",
            """{"THRESHOLD":181}""",
            """{"THRESHOLD":-2}""",
            """{"APP_THEME":"unknown"}""",
            """{"FORCELIST":[["x"]]}""",
            """{"FORCELIST":"(x) => $2"}""",
            """{"WHITELIST":"["}"""
        )) {
            rejected("Invalid config rejected safely", { it is IllegalArgumentException || it is JSONException }) {
                decode(json, defaults)
            }
        }

        val exportedDefaults = JSONObject(encode(defaults))
        verify(exportedDefaults.length() == fields.size + 1, "Export contains only schema and version")
        val partial = decode("""{"THRESHOLD":40}""", setting(defaults, "ENABLED", true))
        verify(values(importedConfig(partial))["ENABLED"] == true, "Partial import preserves unrelated field")

        val save = store.getMethod("save", Context::class.java, config)
        rejected("Failed writes are reported to caller", { it is IllegalStateException }) {
            save.invoke(null, fakePreferencesContext(commitSucceeds = false), defaults)
        }
        save.invoke(null, fakePreferencesContext(commitSucceeds = true), defaults)
        verify(true, "Successful write returns")

        val longRule = "好".repeat(19000)
        var large = defaults
        for ((key, value) in listOf(
            "WHITELIST" to longRule,
            "BLACKLIST" to "literal:$longRule",
            "FORCELIST" to "$longRule => 好"
        )) large = setting(large, key, value)

        val exported = encode(large).toByteArray(Charsets.UTF_8)
        verify(exported.size > 100000, "Regression fixture exceeds old file limit")
        val reader = store.getMethod("readConfigText", InputStream::class.java)
        val text = reader.invoke(null, ByteArrayInputStream(exported)) as String
        verify(values(importedConfig(decode(text, defaults))) == values(large),
            "Large Unicode file exports and imports losslessly")

        val limit = store.getField("MAX_CONFIG_BYTES").getInt(null)
        rejected("Stream is bounded", { it is IOException }) {
            reader.invoke(null, ByteArrayInputStream(ByteArray(limit + 1)))
        }
        val atLimit = reader.invoke(null, ByteArrayInputStream(ByteArray(limit))) as String
        verify(atLimit.length == limit, "Exact byte boundary accepted")
        rejected("JSON limit counts UTF-8 bytes", { it is IllegalArgumentException && it.message.orEmpty().contains("512 KB") }) {
            decode("好".repeat(limit / 3 + 1), defaults)
        }

        result.putInt("unicodeFixtureBytes", exported.size)
        result.putString("result", "PASS $checks installed-APK config checks; " + fields.size + " fields")
    }

    private fun fakePreferencesContext(commitSucceeds: Boolean): Context {
        val editor = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)
        ) { proxy, method, _ -> if (method.name == "commit") commitSucceeds else proxy }
        val preferences = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SharedPreferences::class.java)
        ) { _, method, _ -> if (method.name == "edit") editor else null } as SharedPreferences
        return object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = preferences
        }
    }

    private fun rejected(reason: String, expected: (Throwable) -> Boolean, operation: () -> Unit) {
        try {
            operation()
        } catch (failure: InvocationTargetException) {
            verify(expected(failure.targetException), reason)
            return
        }
        throw AssertionError("$reason (operation succeeded)")
    }

    private fun roundTrip(value: Any) {
        val restored = importedConfig(decode(encode(value), defaults))
        verify(values(value) == values(restored), "Lossless configuration round trip")
    }

    private fun verify(condition: Boolean, reason: String) {
        checks++
        if (!condition) throw AssertionError(reason)
    }

    private fun setting(base: Any, key: String, value: Any): Any =
        config.getMethod("with", String::class.java, Any::class.java).invoke(base, key, value)

    private fun decode(json: String, base: Any): Any =
        store.getMethod("decode", String::class.java, config).invoke(null, json, base)

    private fun importedConfig(imported: Any): Any = imported.javaClass.getMethod("config").invoke(imported)

    private fun values(value: Any): Map<*, *> = config.getMethod("getValues").invoke(value) as Map<*, *>

    private fun encode(value: Any): String = store.getMethod("encode", config).invoke(null, value) as String
}
