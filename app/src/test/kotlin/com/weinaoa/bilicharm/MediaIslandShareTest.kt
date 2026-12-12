/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import org.json.JSONObject

object MediaIslandShareTest {
    private class Service
    private class Legacy(val owner: Service)
    private class Builder(val other: Service, val context: Service) {
        companion object { @JvmField val shared = Service() }
    }

    private fun checkLiveServiceField() {
        val service = Service::class.java
        val helper = Builder::class.java
        val context = helper.getDeclaredField("context")
        val other = helper.getDeclaredField("other")
        check(liveServiceField(Legacy::class.java, service) { error("unique owner") }.name == "owner")
        check(liveServiceField(helper, service) { setOf(context, helper.getDeclaredField("shared")) } == context)
        check(liveServiceField(helper, service) { setOf(other) } == other)
        for (reads in listOf(emptySet(), setOf(context, other))) {
            check(runCatching { liveServiceField(helper, service) { reads } }.exceptionOrNull() is NoSuchFieldException)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        checkLiveServiceField()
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
