/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import org.json.JSONException
import org.json.JSONObject

internal object MediaIslandShare {
    const val SETTING = "MEDIA_ISLAND_SHARE"
    const val EXTRA = "miui.focus.param.media"

    // The 8.95 session ID concatenates avid and page without a separator.
    fun videoUrl(aid: Long, page: Int, mediaId: String?): String? {
        return if (mediaId == "$aid$page") pageUrl(aid, page) else null
    }

    fun pageUrl(aid: Long, page: Int): String? {
        if (aid <= 0 || page < 0) return null
        val url = "https://www.bilibili.com/video/av$aid"
        return if (page > 1) "$url?p=$page" else url
    }

    fun roomUrl(id: Long): String? = if (id > 0) "https://live.bilibili.com/$id" else null

    fun payload(existing: String?, title: String?, content: String?, url: String?): String? {
        if (url == null || title.isNullOrBlank()) return null
        return try {
            val root = if (existing == null) JSONObject() else JSONObject(existing)
            fun child(parent: JSONObject, key: String): JSONObject =
                if (parent.has(key)) parent.getJSONObject(key) else JSONObject().also { parent.put(key, it) }
            val share = child(child(child(root, "param_v2"), "param_island"), "shareData")
            if (share.optString("shareContent").isNotBlank()) return null
            share.put("title", title).put("content", content?.takeIf { it.isNotBlank() } ?: title)
                .put("shareContent", url)
            root.toString()
        } catch (_: JSONException) {
            null
        }
    }
}
