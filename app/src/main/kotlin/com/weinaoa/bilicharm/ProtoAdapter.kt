package com.weinaoa.bilicharm

import java.lang.reflect.Method
import java.util.*
import org.json.*

/**

 * Copies protobuf messages, preserving unknown fields and non-text metadata.

 */
class ProtoAdapter {
    data class Report(val reply: Any?, val stats: Merger.Stats, val before: IntArray, val after: IntArray, val binStart: Int, val details: String) {
        fun reply(): Any? = reply

        fun stats(): Merger.Stats = stats

        fun before(): IntArray = before

        fun after(): IntArray = after

        fun binStart(): Int = binStart

        fun details(): String = details
    }

    companion object {
        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun transformReply(reply: Any?, options: Merger.Options): Any? {
            return process(reply, options).reply()
        }

        @JvmStatic @Throws(ReflectiveOperationException::class)
        fun process(reply: Any?, options: Merger.Options): Report {
            var start: Long = System.nanoTime()
            var stats: Merger.Stats = Merger.Stats()
            if ((reply == null)) {
                return Report(null, stats, IntArray(0), IntArray(0), 0, "")
            }
            var original: MutableList<*> = ((reply)!!.javaClass.getMethod("getElemsList").invoke(reply) as MutableList<*>)
            run { stats.output = original.size; stats.input = stats.output; stats.input }
            if (((!options.enabled() || original.isEmpty()) || (original.size > 30000))) {
                stats.ignored = original.size
                return Report(reply, stats, IntArray(0), IntArray(0), 0, "")
            }
            var type: Class<*> = (original.get(0))!!.javaClass
            var content: Method = type.getMethod("getContent")
            var progress: Method = type.getMethod("getProgress")
            var mode: Method = type.getMethod("getMode")
            var pool: Method = type.getMethod("getPool")
            var size: Method = type.getMethod("getFontsize")
            var weight: Method = type.getMethod("getWeight")
            var likes: Method = type.getMethod("getLikeCount")
            var items: MutableList<Merger.Item> = ArrayList()
            var metadata: MutableMap<Int, Display.Meta> = HashMap()
            var special: MutableMap<Int, JSONArray> = HashMap()
            run {
                var i: Int = 0
                while ((i < original.size)) {
                    var e: Any? = original.get(i)
                    var text: String = (content.invoke(e) as String)
                    var m: Int = (mode.invoke(e) as Int)
                    if ((m == 7)) {
                        try {
                            var a: JSONArray = JSONArray(text)
                            if (((a.length() < 5) || !(a.get(4) is String))) {
                                throw JSONException("not text")
                            }
                            special.put(i, a)
                            text = a.getString(4)
                        } catch (invalid: JSONException) {
                            m = 9
                        }
                    }
                    items.add(Merger.Item(i, (progress.invoke(e) as Int), m, (pool.invoke(e) as Int), text))
                    metadata.put(i, Display.Meta((size.invoke(e) as Int), (weight.invoke(e) as Int), (likes.invoke(e) as Long)))
                    i++
                }
            }
            var merged: Merger.Result = Merger.run(items, options)
            stats = merged.stats()
            var outputs: MutableList<Display.Output> = Display.apply(merged.groups(), metadata, options, stats)
            var result: MutableList<Any?> = ArrayList()
            var details: StringBuilder = StringBuilder()
            var detailCount: Int = 0
            var minTime: Int = items.stream().mapToInt { it.time() }.min().orElse(0)
            var binStart: Int = maxOf(0, (minTime / 10000))
            var before: IntArray = IntArray(120)
            var after: IntArray = IntArray(120)
            for (i in items) {

                before[bin(i.time(), binStart)]++
            }
            for (o in outputs) {

                var old: Any? = original.get(o.representative.index())
                var next: Any? = old
                if (o.group.process) {
                    var text: String = o.text
                    if ((o.mode == 7)) {
                        try {
                            var a: JSONArray = JSONArray((special.get(o.representative.index()))!!.toString())
                            a.put(4, text)
                            text = a.toString()
                        } catch (e: JSONException) {
                            throw IllegalArgumentException(e)
                        }
                    }
                    var meta: Display.Meta? = metadata.get(o.representative.index())
                    var hot: Boolean = (((((type.getMethod("getAttr").invoke(old) as Int)) and 4)) != 0)
                    if (((((((!text.equals(content.invoke(old)) || (o.mode != (mode.invoke(old) as Int))) || (o.size != (meta)!!.size)) || (o.weight != (meta)!!.weight())) || (o.likes != (meta)!!.likes())) || o.clearAnimation) || hot)) {
                        var b: Any? = type.getMethod("toBuilder").invoke(old)
                        var bt: Class<*> = (b)!!.javaClass
                        bt.getMethod("setContent", String::class.java).invoke(b, text)
                        bt.getMethod("setMode", Int::class.javaPrimitiveType!!).invoke(b, o.mode)
                        bt.getMethod("setFontsize", Int::class.javaPrimitiveType!!).invoke(b, o.size)
                        bt.getMethod("setWeight", Int::class.javaPrimitiveType!!).invoke(b, o.weight)
                        bt.getMethod("setLikeCount", Long::class.javaPrimitiveType!!).invoke(b, o.likes)
                        if (o.clearAnimation) {
                            bt.getMethod("setAnimation", String::class.java).invoke(b, "")
                        }
                        if (hot) {
                            bt.getMethod("setColorfulValue", Int::class.javaPrimitiveType!!).invoke(b, 0)
                        }
                        next = bt.getMethod("build").invoke(b)
                    }
                }
                result.add(next)
                after[bin(o.representative.time(), binStart)]++
                if (((options.config.b("REPORT_DETAILS") && (o.group.count > 1)) && (detailCount++ < 20))) {
                    details.append((o.representative.time() / 1000)).append("s  ×").append(o.group.count).append("  ").append(o.text.substring(0, minOf(160, o.text.length))).append('\n')
                    run {
                        var i: Int = 0
                        while ((i < minOf(3, o.group.peers.size))) {
                            var t: String = (o.group.peers.get(i))!!.text()
                            details.append("  · ").append(t.substring(0, minOf(100, t.length))).append('\n')
                            i++
                        }
                    }
                }
            }
            var builder: Any? = (reply)!!.javaClass.getMethod("toBuilder").invoke(reply)
            (builder)!!.javaClass.getMethod("clearElems").invoke(builder)
            (builder)!!.javaClass.getMethod("addAllElems", Iterable::class.java).invoke(builder, result)
            var transformed: Any? = (builder)!!.javaClass.getMethod("build").invoke(builder)
            stats.elapsedMs = (((System.nanoTime() - start)) / 1000000)
            return Report(transformed, stats, before, after, binStart, details.toString())
        }

        @JvmStatic private fun bin(time: Int, start: Int): Int {
            return maxOf(0, minOf(119, ((time / 10000) - start)))
        }
    }
}
