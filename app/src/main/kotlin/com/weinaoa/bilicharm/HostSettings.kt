package com.weinaoa.bilicharm

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import org.json.JSONObject

/**

 * Private host cache: keeps gestures usable when HyperOS blocks the module provider.

 */
class HostSettings {
    constructor() {

    }

    companion object {
        @Volatile private var foregroundSave = false
        @Volatile private var changeListener: java.util.function.Consumer<Config>? = null

        @JvmStatic fun onChanged(listener: java.util.function.Consumer<Config>) {
            changeListener = listener
        }

        @JvmStatic private fun changed(config: Config) {
            var listener = changeListener
            if ((listener != null)) {
                listener.accept(config)
            }
        }

        @JvmStatic private fun prefs(c: Context): SharedPreferences {
            try {
                val host = c.createPackageContext("tv.danmaku.bili", 0)
                // Stable on-disk name: reuse the pre-BiliCharm cache when the app package changes.
                return host.getSharedPreferences("bili_tools_settings_cache", Context.MODE_PRIVATE)
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                throw IllegalStateException(e)
            }
        }

        @JvmStatic @Throws(Exception::class)
        @Synchronized fun read(c: Context): Config {
            val p = prefs(c)
            val cached = p.getString("config", null)
            val fallback = if (cached == null) Config() else SettingsStore.decode(cached, Config()).config()
            if (EmbeddedModule.active || foregroundSave) return fallback
            try {
                // Web, player and download processes must never rewrite a stale SharedPreferences
                // snapshot over the main process's cache. The module provider is their live source.
                if (!isMainProcess()) {
                    val remote = c.contentResolver.call(SettingsProvider.URI, "read", null, null)
                    return if (remote != null && remote.getLong("revision", 0) > 0)
                        SettingsStore.decode(remote.getString("config", ""), Config()).config() else fallback
                }
                val pending = p.getString("pending", null)
                if (pending != null) {
                    val input = Bundle().apply { putString("config", pending) }
                    val saved = c.contentResolver.call(SettingsProvider.URI, "write", null, input)
                    if (saved?.getBoolean("ok") != true) return fallback
                    if (!p.editAndCommit {
                            remove("pending")
                            putString("backup_authority", SettingsProvider.URI.authority)
                            putLong("module_revision", saved.getLong("revision", 0))
                        }) return fallback
                }
                val remote = c.contentResolver.call(SettingsProvider.URI, "read", null, null) ?: return fallback
                val revision = remote.getLong("revision", 0)
                if (revision > 0 && fallback.s("APP_LANGUAGE") != SettingsStore.decode(remote.getString("config", ""), Config()).config().s("APP_LANGUAGE"))
                    android.util.Log.i("BiliCharmSettings", "cache reconciliation local=${p.getLong("module_revision", 0)} remote=$revision pending=${p.contains("pending")}")
                if (cached != null && revision == 0L && p.getString("backup_authority", "") != SettingsProvider.URI.authority) {
                    val input = Bundle().apply { putString("config", cached) }
                    val saved = c.contentResolver.call(SettingsProvider.URI, "write", null, input)
                    if (saved?.getBoolean("ok") == true && !p.editAndCommit {
                            putString("backup_authority", SettingsProvider.URI.authority)
                            putLong("module_revision", saved.getLong("revision", 0))
                        }) {
                        android.util.Log.w("BiliCharmSettings", "Could not record the backup revision")
                    }
                    return fallback
                }
                if (cached != null && !SettingsSaveContract.useRemote(p.getLong("module_revision", 0), revision, p.contains("pending"))) return fallback
                val config = SettingsStore.decode(remote.getString("config", ""), Config()).config()
                val json = SettingsStore.encode(config)
                if (cached != json || p.getLong("module_revision", 0) != revision) {
                    val written = p.editAndCommit {
                        putString("config", json)
                        putLong("module_revision", revision)
                        putString("backup_authority", SettingsProvider.URI.authority)
                    }
                    if (!written) android.util.Log.w("BiliCharmSettings", "Could not refresh the host cache")
                }
                return config
            } catch (unavailable: Exception) { return fallback }
        }

        @JvmStatic @Throws(Exception::class)
        @Synchronized fun write(c: Context, key: String, value: Any?): Config {
            check(isMainProcess()) { "本地设置保存失败，请重试" }
            var latest: Config? = read(c)
            var next: Config = (latest)!!.with(key, value)
            if (EmbeddedModule.active) return replace(c, next)
            var p: SharedPreferences = prefs(c)
            var pending: JSONObject = JSONObject(p.getString("pending", "{}"))
            (pending)!!.put(key, next.values.get(key))
            if (!p.editAndCommit {
                    putString("config", SettingsStore.encode(next))
                    putString("pending", pending.toString())
                }) {
                throw IllegalStateException("本地设置保存失败，请重试")
            }
            changed(next)
            return read(c)
        }

        @JvmStatic fun pending(c: Context): Boolean {
            return prefs(c).contains("pending")
        }

        /** Called only after the module-owned foreground bridge acknowledges this exact config. */
        @JvmStatic @Synchronized fun beginForegroundSave() { foregroundSave = true }
        @JvmStatic @Synchronized fun cancelForegroundSave() { foregroundSave = false }

        @JvmStatic @Synchronized fun confirmed(c: Context, config: Config, revision: Long) {
            check(isMainProcess()) { "本地设置保存失败，请重试" }
            require(revision > 0)
            val json = SettingsStore.encode(config)
            check(prefs(c).editAndCommit {
                putString("config", json)
                putString("backup_authority", SettingsProvider.URI.authority)
                putLong("module_revision", revision)
                remove("pending")
            }) { "本地设置保存失败，请重试" }
            android.util.Log.i("BiliCharmSettings", "host cache confirmed pid=${android.os.Process.myPid()} matches=${prefs(c).getString("config", null) == json}")
            android.util.Log.i("BiliCharmSettings", "cache backend=${prefs(c).javaClass.name} diskHasLanguage=${runCatching { java.io.File(c.applicationInfo.dataDir, "shared_prefs/bili_tools_settings_cache.xml").readText().contains("APP_LANGUAGE") }.getOrDefault(false)}")
            foregroundSave = false
            changed(config)
        }

        @JvmStatic @Throws(Exception::class)
        @Synchronized fun replace(c: Context, config: Config): Config {
            check(isMainProcess()) { "本地设置保存失败，请重试" }
            var json: String = SettingsStore.encode(config)
            if (!prefs(c).editAndCommit {
                    putString("config", json)
                    // No provider or foreground bridge exists for an embedded module.
                    if (EmbeddedModule.active) remove("pending") else putString("pending", json)
                }) {
                throw IllegalStateException("配置未能写入，请重试")
            }
            changed(config)
            return read(c)
        }

        @JvmStatic internal fun isMainProcess(): Boolean {
            val process = if (android.os.Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName()
                else runCatching { java.io.File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrNull()
            return SettingsSaveContract.cacheWriter(process)
        }
    }
}
