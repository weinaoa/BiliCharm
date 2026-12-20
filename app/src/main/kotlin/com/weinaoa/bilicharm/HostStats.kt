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

        @Synchronized fun record(c: Context, json: String) {
            val config = HostSettings.read(c)
            if (!config.b("REPORT_STATS")) return
            val report = JSONObject(json)
            if (!config.b("REPORT_DETAILS")) report.remove("details")
            val input = report.getLong("input")
            val output = report.getLong("output")
            if (input !in 0L..30000L || output !in 0L..input) return
            // Only the main process can safely write the shared host file.
            if (!HostSettings.isMainProcess() && !EmbeddedModule.active) {
                val extras = Bundle().apply { putString("json", report.toString()) }
                c.contentResolver.call(SettingsProvider.URI, "report", null, extras)
                return
            }
            val p = prefs(c)
            p.edit {
                putBoolean("initialized", true)
                putString("last", report.toString())
                putLong("updated", System.currentTimeMillis())
                putLong("responses", p.getLong("responses", 0) + 1)
                putLong("input", p.getLong("input", 0) + input)
                putLong("output", p.getLong("output", 0) + output)
                if (!EmbeddedModule.active) {
                    if (!p.contains("pendingId")) putString("pendingId", java.util.UUID.randomUUID().toString())
                    putLong("pendingResponses", p.getLong("pendingResponses", 0) + 1)
                    putLong("pendingInput", p.getLong("pendingInput", 0) + input)
                    putLong("pendingOutput", p.getLong("pendingOutput", 0) + output)
                }
            }
        }

        @Synchronized fun flush(c: Context, config: Config) {
            val p = prefs(c)
            val id = p.getString("pendingId", null) ?: return
            val last = JSONObject(p.getString("last", "{}"))
            if (!config.b("REPORT_DETAILS") || last.toString().length > 20000) last.remove("details")
            val extras = Bundle().apply {
                putString("json", last.toString())
                putString("batchId", id)
                putLong("responses", p.getLong("pendingResponses", 0))
                putLong("input", p.getLong("pendingInput", 0))
                putLong("output", p.getLong("pendingOutput", 0))
            }
            val ack = try {
                c.contentResolver.call(SettingsProvider.URI, "report", null, extras)
            } catch (_: Exception) { return } // Provider temporarily unavailable on some Android systems.
            if (ack?.getString("accepted") == id) p.edit {
                remove("pendingId")
                remove("pendingResponses")
                remove("pendingInput")
                remove("pendingOutput")
            }
        }

        @JvmStatic @Synchronized fun clear(c: Context) {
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
