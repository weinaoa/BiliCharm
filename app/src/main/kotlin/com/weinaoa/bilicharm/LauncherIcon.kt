/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Only the module process changes its own launcher alias; the settings activity stays enabled. */
internal object LauncherIcon {
    private fun component(context: Context) = ComponentName(context.packageName, "${context.packageName}.SettingsLauncher")
    fun state(context: Context): Int = context.packageManager.getComponentEnabledSetting(component(context))
    fun restore(context: Context, state: Int) = context.packageManager.setComponentEnabledSetting(component(context), state, PackageManager.DONT_KILL_APP)
    fun apply(context: Context, hidden: Boolean) {
        val wanted = if (hidden) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        if (state(context) != wanted) restore(context, wanted)
    }
}
