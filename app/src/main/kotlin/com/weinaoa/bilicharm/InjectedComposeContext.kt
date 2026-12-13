/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources
import java.io.File

internal object EmbeddedModule {
    @Volatile private var archive: ApplicationInfo? = null
    val active get() = archive != null

    fun initialize(host: Context, module: ApplicationInfo) {
        if (HostApk.isEmbedded(File(module.sourceDir), host.cacheDir, BuildConfig.APPLICATION_ID)) {
            archive = ApplicationInfo(module).apply { publicSourceDir = sourceDir }
        }
    }

    fun resources(host: Context): Resources? =
        archive?.let { host.packageManager.getResourcesForApplication(it) }

    fun supports(key: String) = !active || key != "HIDE_LAUNCHER_ICON"
}

/** Compose's own accessibility strings and drawables must resolve in this APK, not the host. */
internal fun injectedComposeContext(host: Context): Context {
    val embedded = EmbeddedModule.resources(host)
    val module = if (embedded == null) host.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY) else null
    val moduleResources = embedded ?: requireNotNull(module).resources
    val moduleTheme = module?.theme ?: moduleResources.newTheme().apply { applyStyle(R.style.AppTheme, true) }
    return object : ContextWrapper(host) {
        override fun getResources(): Resources = moduleResources
        override fun getAssets(): AssetManager = moduleResources.assets
        override fun getTheme(): Resources.Theme = moduleTheme
        override fun startActivity(intent: Intent) { host.startActivity(intent) }
    }
}
