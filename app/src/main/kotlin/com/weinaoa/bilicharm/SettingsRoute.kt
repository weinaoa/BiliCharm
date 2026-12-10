package com.weinaoa.bilicharm

import android.content.Context
import android.content.Intent

/**

 * A launcher request consumed only by the module inside Bilibili.

 */
class SettingsRoute {
    constructor() {

    }

    companion object {
        @JvmField val HOST: String = "tv.danmaku.bili"

        @JvmField val ACTION: String = "com.weinaoa.bilicharm.OPEN_SETTINGS"

        @JvmField val EXTRA: String = "com.weinaoa.bilicharm.open_settings"

        @JvmField val PREFERENCES: String = "com.bilibili.app.preferences.BiliPreferencesActivity"

        @JvmStatic fun launch(context: Context): Intent? {
            var intent: Intent? = context.getPackageManager().getLaunchIntentForPackage(HOST)
            if ((intent == null)) {
                return null
            }
            return mark(intent).addFlags((Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }

        @JvmStatic fun mark(intent: Intent): Intent {
            return (intent)!!.setAction(ACTION).putExtra(EXTRA, true)
        }

        @JvmStatic fun consume(intent: Intent?): Boolean {
            if ((((intent == null) || !ACTION.equals((intent)!!.getAction())) || !(intent)!!.getBooleanExtra(EXTRA, false))) {
                return false
            }
            (intent)!!.removeExtra(EXTRA)
            return true
        }
    }
}
