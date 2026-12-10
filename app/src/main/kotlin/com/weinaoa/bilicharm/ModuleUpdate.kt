/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import org.json.JSONObject

/** Anonymous, read-only release lookup; credentials and configuration are never sent. */
internal object ModuleUpdate {
    sealed interface Result {
        data class Available(val release: ModuleUpdatePolicy.Release) : Result
        data object Unavailable : Result
        data object RateLimited : Result
        data class Failed(val reason: String) : Result
    }
    fun check(): Result {
        val connection = URL(ModuleUpdatePolicy.API).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "BiliCharm/${BuildConfig.VERSION_NAME}")
            when (val code = connection.responseCode) {
                404 -> Result.Unavailable
                403, 429 -> Result.RateLimited
                200 -> {
                    val bytes = ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (bytes.size() + count > 256 * 1024) return Result.Failed("响应过大")
                            bytes.write(buffer, 0, count)
                        }
                    }
                    val json = JSONObject(bytes.toString("UTF-8"))
                    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return Result.Unavailable
                    val release = ModuleUpdatePolicy.release(json.optString("tag_name"), json.optString("html_url"))
                    if (release == null) Result.Failed("发布信息格式无效") else Result.Available(release)
                }
                else -> Result.Failed("HTTP $code")
            }
        } catch (error: Exception) { Result.Failed(error.javaClass.simpleName) }
        finally { connection.disconnect() }
    }
}
