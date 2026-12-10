/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import org.json.JSONObject
import androidx.core.content.edit

/** Module-UID writes, including the launcher alias. No host process changes another package. */
internal object ModulePreferences {
    @Synchronized fun save(context: Context, config: Config, notify: Boolean = true): Long {
        val previous = LauncherIcon.state(context)
        LauncherIcon.apply(context, config.b("HIDE_LAUNCHER_ICON"))
        val prefs = context.getSharedPreferences("settings", 0)
        val revision = SettingsSaveContract.nextRevision(prefs.getLong("module_revision", 0), System.currentTimeMillis())
        try {
            check(prefs.editAndCommit {
                putString("config_v2", SettingsStore.encode(config))
                putLong("module_revision", revision)
            }) {
                "模块设置保存失败，请重试"
            }
        }
        catch (error: Exception) { LauncherIcon.restore(context, previous); throw error }
        if (!config.b("REPORT_DETAILS")) runCatching {
            val stats = context.getSharedPreferences("stats", 0)
            val last = JSONObject(stats.getString("last", "{}"))
            last.remove("details")
            stats.edit { putString("last", last.toString()) }
        }
        if (notify) context.contentResolver.notifyChange(SettingsProvider.URI, null)
        return revision
    }
    @Synchronized fun snapshot(context: Context): Pair<Config, Long> =
        SettingsStore.load(context) to context.getSharedPreferences("settings", 0).getLong("module_revision", 0)
}
