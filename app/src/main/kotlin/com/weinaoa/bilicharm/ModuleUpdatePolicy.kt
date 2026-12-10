/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.net.URI

internal object ModuleUpdatePolicy {
    private const val REPOSITORY_PATH = "weinaoa/BiliCharm"
    const val REPOSITORY = "https://github.com/$REPOSITORY_PATH"
    const val API = "https://api.github.com/repos/$REPOSITORY_PATH/releases/latest"
    data class Release(val tag: String, val url: String)
    enum class Notice { CURRENT, IGNORED, NEW }
    fun notice(release: Release, current: String, ignored: String): Notice = when {
        !newer(release.tag, current) -> Notice.CURRENT
        release.tag == ignored -> Notice.IGNORED
        else -> Notice.NEW
    }
    private fun version(text: String): List<Int>? {
        val match = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:[-+][A-Za-z0-9.-]+)?$").matchEntire(text) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }
    fun newer(candidate: String, current: String): Boolean {
        val a = version(candidate) ?: return false
        val b = version(current) ?: return false
        return a.zip(b).firstOrNull { it.first != it.second }?.let { it.first > it.second } ?: false
    }
    fun release(tag: String, url: String): Release? {
        if (tag.length > 80 || version(tag) == null) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host != "github.com" || uri.userInfo != null || uri.port != -1 ||
            !uri.path.startsWith("/$REPOSITORY_PATH/releases/tag/", ignoreCase = true) || uri.query != null || uri.fragment != null) return null
        return Release(tag, url)
    }
}
