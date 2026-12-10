package com.weinaoa.bilicharm

import org.json.*

class Diagnostics {
    companion object {
        @JvmStatic fun json(r: ProtoAdapter.Report): String {
            try {
                var s = r.stats()
                var j: JSONObject = JSONObject()
                j.put("input", s.input).put("output", s.output).put("merged", s.merged).put("blacklisted", s.blacklisted).put("whitelisted", s.whitelisted).put("ignored", s.ignored).put("forced", s.forced).put("maxCombo", s.maxCombo).put("candidateLimited", s.candidateLimited).put("dropped", s.dropped).put("enlarged", s.enlarged).put("shrunk", s.shrunk).put("scrolled", s.scrolled).put("maxDensity", s.maxDensity).put("elapsedMs", s.elapsedMs).put("binStart", r.binStart()).put("details", r.details())
                var before: JSONArray = JSONArray()
                var after: JSONArray = JSONArray()
                for (n in r.before()) {

                    before.put(n)
                }
                for (n in r.after()) {

                    after.put(n)
                }
                j.put("before", before).put("after", after)
                return j.toString()
            } catch (e: JSONException) {
                return "{}"
            }
        }
    }
}
