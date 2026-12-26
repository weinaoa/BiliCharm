package com.weinaoa.bilicharm

import android.content.Context
import android.content.SharedPreferences
import org.json.*
import java.util.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets.UTF_8

class SettingsStore {
    data class Imported(val config: Config, val skipped: MutableList<String>) {
        fun config(): Config = config

        fun skipped(): MutableList<String> = skipped
    }

    companion object {
        const val MAX_CONFIG_BYTES = 512_000

        @JvmStatic fun readConfigText(input: InputStream): String {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                if (bytes.size() + count > MAX_CONFIG_BYTES) {
                    throw IOException("配置不能超过 512 KB")
                }
                bytes.write(buffer, 0, count)
            }
            return bytes.toString(UTF_8.name())
        }

        @JvmStatic fun load(context: Context): Config {
            var prefs = context.getSharedPreferences("settings", 0)
            var json: String? = prefs.getString("config_v2", null)
            if ((json != null)) {
                try {
                    return decode(json, Config()).config()
                } catch (bad: Exception) {
                    return Config()
                }
            }
            val config = if (listOf("enabled", "window", "fuzzy", "count").any(prefs::contains)) {
                migrateLegacy(prefs)
            } else {
                Config()
            }
            save(context, config)
            return config
        }

        internal fun migrateLegacy(prefs: SharedPreferences): Config = Config(mutableMapOf(
            "ENABLED" to prefs.getBoolean("enabled", false),
            "FUZZY" to prefs.getBoolean("fuzzy", false),
            "THRESHOLD" to prefs.getInt("window", 20),
            "DANMU_MARK" to if (prefs.getBoolean("count", false)) "suffix" else "off",
            "MARK_STYLE" to "x",
        ))

        @JvmStatic fun save(context: Context, config: Config) {
            if (!context.getSharedPreferences("settings", 0).editAndCommit {
                    putString("config_v2", encode(config))
                }) {
                throw IllegalStateException("模块设置保存失败，请重试")
            }
        }

        @JvmStatic fun encode(config: Config): String {
            try {
                var json: JSONObject = JSONObject(config.values)
                (json)!!.put("_PAKKU_ANDROID_VERSION", 2)
                var force: JSONArray = JSONArray()
                for (line in java.util.regex.Pattern.compile("\\R").split(config.s("FORCELIST"))) {

                    if (!line.trim().isEmpty()) {
                        var at: Int = line.indexOf(" => ")
                        force.put(JSONArray().put(line.substring(0, at)).put(line.substring((at + 4))))
                    }
                }
                (json)!!.put("FORCELIST", force)
                var white: JSONArray = JSONArray()
                for (line in java.util.regex.Pattern.compile("\\R").split(config.s("WHITELIST"))) {

                    if (!line.trim().isEmpty()) {
                        white.put(JSONArray().put(line).put(""))
                    }
                }
                (json)!!.put("WHITELIST", white)
                return (json)!!.toString(2)
            } catch (e: JSONException) {
                throw IllegalArgumentException(e)
            }
        }

        private fun migrateLiveComponents(json: JSONObject, base: Config) {
            // The tablet arrow used to have its own switch even in builds with a component list.
            if (json.has(LiveComponent.ITEMS)) {
                if (!json.has("LIVE_HIDE_CHAT_TOGGLE")) return
                val arrow = json.remove("LIVE_HIDE_CHAT_TOGGLE")
                require(arrow is Boolean) { "平板弹幕区箭头必须是布尔值" }
                if (!arrow) return
                val items = json.get(LiveComponent.ITEMS)
                require(items is String) { "直播间组件格式错误" }
                val existing = LiveComponent.parse(items)
                json.put(LiveComponent.ITEMS, LiveComponent.encode(existing + LiveComponent.CHAT_TOGGLE))
                // Never activate other choices that the user parked under a disabled master.
                if (existing.isEmpty() || !json.has(LiveComponent.ENABLED)) json.put(LiveComponent.ENABLED, true)
                return
            }
            val selected = base.liveComponents.toMutableSet()
            var found = false
            for (component in LiveComponent.entries) {
                val key = "LIVE_HIDE_${component.name}"
                if (!json.has(key)) continue
                val checked = json.remove(key)
                require(checked is Boolean) { "${component.label}必须是布尔值" }
                if (checked) selected.add(component) else selected.remove(component)
                found = true
            }
            if (json.has("LIVE_HIDE_GAME_CARD")) {
                val games = json.remove("LIVE_HIDE_GAME_CARD")
                require(games is Boolean) { "右侧推广卡片设置必须是布尔值" }
                if (games) selected.add(LiveComponent.PROMOTION)
                found = true
            }
            if (!found) return
            json.put(LiveComponent.ITEMS, LiveComponent.encode(selected))
            if (!json.has(LiveComponent.ENABLED)) {
                val enabled = selected.isNotEmpty() && (base.b(LiveComponent.ENABLED) || base.liveComponents.isEmpty())
                json.put(LiveComponent.ENABLED, enabled)
            }
        }

        // A non-default selection wins conflicts. Recover a separately configured button
        // when selection was left at its original pink, including partial legacy backups.
        private fun migrateAccent(json: JSONObject) {
            val oldMode = json.remove("HOME_GLASS_ACTION_COLOR_MODE")
            val oldColor = json.remove("HOME_GLASS_ACTION_COLOR")
            if (oldMode == null && oldColor == null) return
            val mode = "HOME_GLASS_COLOR_MODE"
            val color = "HOME_GLASS_COLOR"
            if (oldMode is String && oldMode in FloatingAccent.options &&
                (!json.has(mode) || json.opt(mode) == "pink")) {
                json.put(mode, oldMode)
                if (oldMode == "custom" && oldColor != null) json.put(color, oldColor)
            } else if (!json.has(mode) && !json.has(color)) {
                if (oldColor != null) json.put(color, oldColor)
                if (oldMode == "default") json.put(mode, "pink")
            }
        }

        @JvmStatic @Throws(JSONException::class)
        fun decode(text: String, base: Config): Imported {
            if (text.length > MAX_CONFIG_BYTES || text.toByteArray(UTF_8).size > MAX_CONFIG_BYTES) {
                throw IllegalArgumentException("配置不能超过 512 KB")
            }
            var json: JSONObject = JSONObject(text)
            migrateLiveComponents(json, base)
            migrateAccent(json)
            // Older exports had one explicit choice for all three bottom bars.
            if (json.has("HOME_GLASS_BOTTOM_BAR") && !json.has("VIDEO_GLASS_BOTTOM_BAR") &&
                !json.has("DYNAMIC_GLASS_BOTTOM_BAR")) {
                val shared = json.get("HOME_GLASS_BOTTOM_BAR")
                json.put("VIDEO_GLASS_BOTTOM_BAR", shared)
                json.put("DYNAMIC_GLASS_BOTTOM_BAR", shared)
            }
            var map: MutableMap<String, Any?> = LinkedHashMap(base.values)
            var skipped: MutableList<String> = ArrayList()
            var recognized: Int = 0
            run {
                var it: MutableIterator<String> = (json)!!.keys()
                while (it.hasNext()) {
                    var key: String = it.next()
                    if (key.equals("DANMU_SUBSCRIPT")) {
                        if (!((json)!!.get(key) is Boolean)) {
                            throw IllegalArgumentException("旧下标设置必须是布尔值")
                        }
                        continue
                    }
                    if (!map.containsKey(key)) {
                        if (!key.startsWith("_")) {
                            skipped.add(key)
                        }
                        continue
                    }
                    var value: Any? = (json)!!.get(key)
                    if (value is JSONObject) {
                        throw IllegalArgumentException((("不支持压缩字段 " + key) + "，请从原插件设置页导出 JSON"))
                    }
                    val arr = value as? JSONArray
                    if (arr != null) {
                        var lines: StringBuilder = StringBuilder()
                        run {
                            var i: Int = 0
                            while ((i < (arr)!!.length())) {
                                var pair: JSONArray? = (arr)!!.optJSONArray(i)
                                var line: String
                                if (key.equals("FORCELIST")) {
                                    if (((pair == null) || (pair.length() != 2))) {
                                        throw IllegalArgumentException("FORCELIST 应为 [正则, 替换] 数组")
                                    }
                                    line = ((pair.getString(0) + " => ") + pair.getString(1))
                                } else {
                                    if (key.equals("WHITELIST")) {
                                        line = (if ((pair == null)) (arr)!!.getString(i) else pair.getString(0))
                                    } else {
                                        if (key.equals("BLACKLIST")) {
                                            if ((pair == null)) {
                                                line = (arr)!!.getString(i)
                                            } else {
                                                line = (((if (pair.getBoolean(0)) "" else "literal:")) + pair.getString(1))
                                            }
                                        } else {
                                            throw IllegalArgumentException((key + "不接受数组"))
                                        }
                                    }
                                }
                                if ((line.contains("\n") || line.contains("\r"))) {
                                    throw IllegalArgumentException("每条规则必须位于一行，换行请使用 \\n 正则转义")
                                }
                                if ((lines.length > 0)) {
                                    lines.append('\n')
                                }
                                lines.append(line)
                                i++
                            }
                        }
                        value = lines.toString()
                    }
                    map.put(key, value)
                    recognized++

                }
            }
            if (((json)!!.has("DANMU_SUBSCRIPT") && ((!(json)!!.has("MARK_STYLE") || (json)!!.optString("MARK_STYLE").equals("auto"))))) {
                map.put("MARK_STYLE", (if ((json)!!.getBoolean("DANMU_SUBSCRIPT")) "subscript" else "x"))
                recognized++
            }
            if ((recognized == 0)) {
                throw IllegalArgumentException("未找到可识别的设置")
            }
            return Imported(Config(map), skipped)
        }
    }
}
