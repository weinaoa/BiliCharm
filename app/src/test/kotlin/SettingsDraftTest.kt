import android.content.SharedPreferences
import com.weinaoa.bilicharm.*
import java.lang.reflect.Proxy

class SettingsDraftTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(value: Boolean, label: String) {
            checks++
            if (!value) {
                throw AssertionError(label)
            }
        }

        @JvmStatic fun main(args: Array<String>) {
            var installed: Config = Config()
            val legacy = Config(mutableMapOf("SPLASH_FOLLOW_DARK" to true, "APP_THEME" to "dark", "LIVE_MEDIA_NOTIFICATION" to false))
            check("SPLASH_FOLLOW_DARK" !in legacy.values, "retired splash option discarded")
            check(legacy.s("APP_THEME") == "dark" && !legacy.b("LIVE_MEDIA_NOTIFICATION"), "unrelated saved settings preserved")
            val upgraded = SettingsStore.decode(
                """{"ENABLED":true,"IMMERSIVE_STATUS_BAR":true,"HOME_GLASS_BOTTOM_BAR":true,"TRIM_ENDING":false}""",
                installed,
            ).config()
            val savedOn = setOf("ENABLED", "IMMERSIVE_STATUS_BAR", "HOME_GLASS_BOTTOM_BAR",
                "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR")
            val bars = listOf("HOME_GLASS_TOP_BAR", "HOME_GLASS_BOTTOM_BAR", "VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR")
            for (mask in 0 until (1 shl bars.size)) {
                val choices = bars.mapIndexed { i, key -> key to (mask and (1 shl i) != 0) }.toMap()
                val restored = SettingsStore.decode(SettingsStore.encode(Config(choices)), upgraded).config()
                check(choices.all { (key, value) -> restored.b(key) == value }, "independent bars: $mask")
            }
            for (field in Config.FIELDS.filter { it.value is Boolean }) {
                check(!installed.b(field.key), "fresh feature off: ${field.key}")
                check(upgraded.b(field.key) == (field.key in savedOn), "saved or missing feature: ${field.key}")
            }
            check(installed.s("DANMU_MARK") == "off" && upgraded.s("DANMU_MARK") == "off", "missing marker stays off")
            val oldParameters = SettingsStore.migrateLegacy(legacyPrefs(mapOf("window" to 35)))
            check(oldParameters.n("THRESHOLD") == 35 && oldParameters.values.values.none { it == true }, "old parameters do not enable features")
            check(oldParameters.s("DANMU_MARK") == "off", "missing legacy marker stays off")
            val oldChoices = SettingsStore.migrateLegacy(legacyPrefs(mapOf("enabled" to true, "fuzzy" to true, "count" to true)))
            check(oldChoices.b("ENABLED") && oldChoices.b("FUZZY"), "explicit legacy options preserved")
            check(oldChoices.s("DANMU_MARK") == "suffix" && oldChoices.s("MARK_STYLE") == "x", "explicit legacy marker preserved")
            check(!oldChoices.b("SAFE_FUZZY"), "legacy migration does not enable a missing advanced option")
            check(installed.n("THRESHOLD") == 20 && installed.n("LIVE_MEDAL_COUNT") == 50 && installed.n("MAX_FONT") == 50, "user parameter defaults")
            check("GESTURE_DISTANCE" !in Config(mutableMapOf("GESTURE_DISTANCE" to 80)).values, "old custom threshold retired")
            check((installed.s("HOME_GLASS_COLOR_MODE").equals("pink") && installed.s("MARK_STYLE").equals("round")), "user appearance defaults")
            var draft: SettingsDraft = SettingsDraft(installed)
            check(!draft.dirty(), "initial clean")
            draft.edit("DANMAKU_AIRBORNE", true)
            check((draft.dirty() && !draft.committed().b("DANMAKU_AIRBORNE")), "edit does not commit")
            check(!SettingsDraft(draft.committed()).current().b("DANMAKU_AIRBORNE"), "new process sees only saved settings")
            draft.discard()
            check((!draft.dirty() && !draft.current().b("DANMAKU_AIRBORNE")), "discard")
            draft.edit("THRESHOLD", 45)
            draft.edit("THRESHOLD", 20)
            check(!draft.dirty(), "revert exact original is clean")
            var old: Config = draft.current()
            try {
                draft.edit("LIVE_MEDAL_COUNT", -1)
                throw AssertionError("invalid edit accepted")
            } catch (expected: IllegalArgumentException) {

            }
            check((draft.current() == old), "invalid edit preserves draft")
            var whole: Config = installed.with("HOME_GLASS_BOTTOM_BAR", true).with("LIVE_MEDAL_COUNT", 75).with("THRESHOLD", 40)
            draft.replace(whole)
            check((draft.current().values.equals(whole.values) && draft.committed().values.equals(installed.values)), "whole module import is still draft")
            draft.saved()
            check((!draft.dirty() && draft.committed().values.equals(whole.values)), "explicit successful save commits all features")
            var gate: HomeStartupGate = HomeStartupGate(500)
            check(!gate.update(0, true, false), "splash hides dock")
            check((!gate.update(100, false, false) && !gate.update(599, false, false)), "settle after splash")
            check(gate.update(600, false, false), "show after exit")
            check((!gate.update(700, true, false) && !gate.update(1200, false, false)), "new splash resets gate")
            check(!gate.update(1500, false, true), "paused page hides dock")
            check((!gate.update(1600, false, false) && gate.update(2100, false, false)), "resume stable")
            var immediate: HomeStartupGate = HomeStartupGate(0)
            check(!immediate.update(0, true, false), "startup cover still hides immediate dock")
            check(immediate.update(1, false, false), "first clear frame has no half second delay")
            check((!immediate.update(2, false, true) && immediate.update(3, false, false)), "return from another page restores immediately")
            check(immediate.selectionReady(1, true), "known initial tab paints immediately")
            check(immediate.allowFirstDraw(true) && immediate.allowFirstDraw(false), "ready dock never delays later draws")
            val measure = HomeStartupGate(0)
            check(!measure.allowFirstDraw(false) && measure.allowFirstDraw(true), "show as soon as the dock is drawable")
            val stalled = HomeStartupGate(0)
            check(!stalled.allowFirstDraw(false) && !stalled.allowFirstDraw(false) &&
                stalled.allowFirstDraw(false) && stalled.allowFirstDraw(false), "unavailable material cannot block startup")
            val pending = HomeStartupGate(0)
            check(!pending.selectionReady(10, false), "unresolved native tab is not an unselected first frame")
            check(pending.selectionReady(26, true), "first resolved tab can be any native page")
            check(pending.selectionReady(27, false), "do not gate later navigation or hidden tabs")
            val unsupported = HomeStartupGate(0)
            check(!unsupported.selectionReady(10, false) && !unsupported.selectionReady(109, false) &&
                unsupported.selectionReady(110, false), "unknown selection must not permanently hide the bar")
            System.out.println((("Draft, defaults and startup: " + checks) + " checks passed"))
        }

        private fun legacyPrefs(values: Map<String, Any>): SharedPreferences =
            Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
                when (method.name) {
                    "getBoolean", "getInt" -> values[args[0] as String] ?: args[1]
                    else -> error("Unexpected preference call: ${method.name}")
                }
            } as SharedPreferences
    }
}
