package com.weinaoa.bilicharm

import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.*
import androidx.core.net.toUri
import androidx.core.content.edit

/**

 * UID-restricted settings reads and bounded local diagnostic reports.

 */
class SettingsProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        var packages: Array<String>? = getContext()!!.getPackageManager().getPackagesForUid(Binder.getCallingUid())
        if (((Binder.getCallingUid() != android.os.Process.myUid()) && (((packages == null) || !packages.asList().contains("tv.danmaku.bili"))))) {
            return null
        }
        var b: Bundle = Bundle()
        if ("stats".equals(method)) {
            var p = getContext()!!.getSharedPreferences("stats", 0)
            b.putString("last", p.getString("last", "{}"))
            for (k in arrayOf("updated", "responses", "input", "output")) {

                b.putLong(k, p.getLong(k, 0))
            }
            return b
        }
        if ("clearStats".equals(method)) {
            getContext()!!.getSharedPreferences("stats", 0).edit { clear() }
            return b
        }
        if (("runtime".equals(method) && (extras != null))) {
            var error: String = (extras)!!.getString("error", "")
            if ((error.length > 500)) {
                error = error.substring(0, 500)
            }
            getContext()!!.getSharedPreferences("runtime", 0).edit {
                putLong("seen", System.currentTimeMillis())
                putBoolean("mergeReady", extras.getBoolean("mergeReady"))
                putBoolean("gestureReady", extras.getBoolean("gestureReady"))
                putBoolean("settingsReady", extras.getBoolean("settingsReady"))
                putString("gestureTrace", extras.getString("gestureTrace", ""))
                putLong("gestureSeen", extras.getLong("gestureSeen"))
                putString("error", error)
                putString("version", extras.getString("version", ""))
                putInt("pid", extras.getInt("pid"))
            }
            return b
        }
        if (("write".equals(method) && (extras != null))) {
            try {
                var config: Config = SettingsStore.decode((extras)!!.getString("config", ""), SettingsStore.load(getContext()!!)).config()
                b.putLong("revision", ModulePreferences.save(context!!, config))
                b.putBoolean("ok", true)
            } catch (e: Exception) {
                b.putString("error", e.message)
            }
            return b
        }
        if ("read".equals(method)) {
            val (config, revision) = ModulePreferences.snapshot(context!!)
            b.putString("config", SettingsStore.encode(config))
            b.putLong("revision", revision)
            return b
        }
        if (("report".equals(method) && (extras != null))) {
            var config: Config = SettingsStore.load(getContext()!!)
            if (!config.b("REPORT_STATS")) {
                return b
            }
            var json: String = (extras)!!.getString("json", "")
            if ((json.length > 20000)) {
                return b
            }
            synchronized(SettingsProvider::class.java) {
                var p = getContext()!!.getSharedPreferences("stats", 0)
                try {
                    var j: org.json.JSONObject = org.json.JSONObject(json)
                    var input: Int = j.getInt("input")
                    var output: Int = j.getInt("output")
                    if (((((input < 0) || (input > 30000)) || (output < 0)) || (output > input))) {
                        return b
                    }
                    if (!config.b("REPORT_DETAILS")) {
                        j.remove("details")
                    }
                    val id = extras.getString("batchId")
                    val batch = id?.let { StatsBatch(it, extras.getLong("responses"), extras.getLong("input"), extras.getLong("output")) }
                    val previous = p.getString("accepted", null)?.let {
                        StatsBatch(it, p.getLong("batchResponses", 0), p.getLong("batchInput", 0), p.getLong("batchOutput", 0))
                    }
                    val delta = if (batch != null) batch.delta(previous) ?: return b else null
                    if (delta?.responses == 0L) {
                        b.putString("accepted", id)
                        return b
                    }
                    if (delta != null && (delta.input < input || delta.output < output)) return b
                    val saved = p.editAndCommit {
                        putString("last", j.toString())
                        putLong("updated", System.currentTimeMillis())
                        putLong("responses", p.getLong("responses", 0) + (delta?.responses ?: 1L))
                        putLong("input", p.getLong("input", 0) + (delta?.input ?: input.toLong()))
                        putLong("output", p.getLong("output", 0) + (delta?.output ?: output.toLong()))
                        if (batch != null) {
                            putString("accepted", batch.id)
                            putLong("batchResponses", batch.responses)
                            putLong("batchInput", batch.input)
                            putLong("batchOutput", batch.output)
                        }
                    }
                    if (saved && batch != null) b.putString("accepted", batch.id)
                } catch (ignored: org.json.JSONException) {

                }
            }
            return b
        }
        return null
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
        return null
    }

    override fun getType(u: Uri): String? {
        return null
    }

    override fun insert(u: Uri, v: ContentValues?): Uri? {
        throw UnsupportedOperationException()
    }

    override fun delete(u: Uri, s: String?, a: Array<out String>?): Int {
        throw UnsupportedOperationException()
    }

    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int {
        throw UnsupportedOperationException()
    }

    companion object {
        @JvmField val URI: Uri = "content://com.weinaoa.bilicharm.settings".toUri()
    }
}
