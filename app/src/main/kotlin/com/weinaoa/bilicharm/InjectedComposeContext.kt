/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Resources

/** Compose's own accessibility strings and drawables must resolve in this APK, not the host. */
internal fun injectedComposeContext(host: Context): Context {
    val module=host.createPackageContext("com.weinaoa.bilicharm",Context.CONTEXT_IGNORE_SECURITY)
    return object : ContextWrapper(host) {
        override fun getResources(): Resources = module.resources
        override fun getAssets(): AssetManager = module.assets
        override fun getTheme(): Resources.Theme = module.theme
        override fun startActivity(intent: Intent) { host.startActivity(intent) }
    }
}
