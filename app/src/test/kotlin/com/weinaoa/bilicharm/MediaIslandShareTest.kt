/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import org.json.JSONObject

object MediaIslandShareTest {
    @JvmStatic fun main(args: Array<String>) {
        val url = MediaIslandShare.videoUrl(170001, 0, "1700010")
        check(url == "https://www.bilibili.com/video/av170001")
        check(MediaIslandShare.videoUrl(170001, 1, "1700011") == url)
        check(MediaIslandShare.videoUrl(170001, 10, "17000110") == "$url?p=10")
        check(MediaIslandShare.videoUrl(170001, 1, "1700021") == null)
        check(MediaIslandShare.videoUrl(0, 1, "01") == null)
        check(MediaIslandShare.roomUrl(123) == "https://live.bilibili.com/123")
        check(MediaIslandShare.roomUrl(0) == null)
        val title = "A \"quoted\" title\n第二行"
        val host = """{"param_v2":{"other":true,"param_island":{"other":1}}}"""
        val json = MediaIslandShare.payload(host, title, "", url)!!
        val v2 = JSONObject(json).getJSONObject("param_v2")
        val island = v2.getJSONObject("param_island")
        val share = island.getJSONObject("shareData")
        check(v2.getBoolean("other") && island.getInt("other") == 1)
        check(share.getString("title") == title && share.getString("content") == title)
        check(share.getString("shareContent") == url && !share.has("pic"))
        check(MediaIslandShare.payload(json, title, "artist", url) == null)
        check(MediaIslandShare.payload("broken", title, "artist", url) == null)
        check(MediaIslandShare.payload(null, "", "artist", url) == null)
        check(MediaIslandShare.payload(null, title, "artist", null) == null)
    }
}
