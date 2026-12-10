/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Foreground save handoff for ROMs which block background content-provider launches. */
class SettingsBridgeActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try {
            require(SettingsSaveContract.allowed(callingPackage, intent.action)) { "Unauthorized settings caller" }
            val json = requireNotNull(intent.getStringExtra("config"))
            val config = SettingsStore.decode(json, SettingsStore.load(this)).config()
            val revision = ModulePreferences.save(this, config, notify = false)
            android.util.Log.i("BiliCharmSettings", "module save complete caller=$callingPackage")
            setResult(RESULT_OK, Intent().putExtra("digest", SettingsSaveContract.digest(json)).putExtra("revision", revision))
        } catch (error: Exception) {
            android.util.Log.w("BiliCharmSettings", "module save failed ${error.javaClass.simpleName}")
            setResult(RESULT_CANCELED, Intent().putExtra("error", error.message ?: error.javaClass.simpleName))
        } finally { finish() }
    }
}
