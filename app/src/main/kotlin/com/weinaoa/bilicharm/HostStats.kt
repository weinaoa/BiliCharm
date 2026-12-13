package com.weinaoa.bilicharm

import android.content.*
import android.os.Bundle
import org.json.JSONObject
import androidx.core.content.edit

/**

 * Reports remain available inside Bili even if the module service is stopped.

 */
class HostStats {
    companion object {
        // Keep the shared host file name so statistics survive the BiliCharm package rename.
        @JvmStatic @Synchronized fun prefs(c: Context): SharedPreferences {
            try {
                var p: SharedPreferences = c.createPackageContext("tv.danmaku.bili", 0).getSharedPreferences("bili_tools_stats", 0)
                if (!EmbeddedModule.active && !p.contains("initialized")) {
                    var old: Bundle? = c.getContentResolver().call(SettingsProvider.URI, "stats", null, null)
                    if ((old != null)) {
                        p.edit {
                            putBoolean("initialized", true)
                            putString("last", old.getString("last", "{}"))
                            for (key in arrayOf("updated", "responses", "input", "output")) {
                                putLong(key, old.getLong(key))
                            }
                        }
                    }
                }
                return p
            } catch (e: Exception) {
                return c.getApplicationContext().getSharedPreferences("bili_tools_stats", 0)
            }
        }

        @JvmStatic @Synchronized fun record(c: Context, json: String) {
            try {
                var config: Config? = HostSettings.read(c)
                if (!(config)!!.b("REPORT_STATS")) {
                    return
                }
                var j: JSONObject = JSONObject(json)
                if (!(config)!!.b("REPORT_DETAILS")) {
                    j.remove("details")
                }
                var p = prefs(c)
                p.edit {
                    putBoolean("initialized", true)
                    putString("last", j.toString())
                    putLong("updated", System.currentTimeMillis())
                    putLong("responses", p.getLong("responses", 0) + 1)
                    putLong("input", p.getLong("input", 0) + j.getInt("input"))
                    putLong("output", p.getLong("output", 0) + j.getInt("output"))
                }
            } catch (ignored: Exception) {

            }
        }

        @JvmStatic fun clear(c: Context) {
            prefs(c).edit {
                clear()
                putBoolean("initialized", true)
            }
            if (EmbeddedModule.active) return
            try {
                c.getContentResolver().call(SettingsProvider.URI, "clearStats", null, null)
            } catch (ignored: Exception) {

            }
        }

        @JvmStatic fun hideDetails(c: Context) {
            try {
                var p = prefs(c)
                var j: JSONObject = JSONObject(p.getString("last", "{}"))
                j.remove("details")
                p.edit { putString("last", j.toString()) }
            } catch (ignored: Exception) {

            }
        }
    }
}
