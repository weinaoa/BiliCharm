/* SPDX-License-Identifier: GPL-3.0-or-later
 * Adapted from pakku.js/core/post_combine.ts; deterministic mobile density sampling.
 */
package com.weinaoa.bilicharm

import java.util.*

class Display {
    data class Meta(val size: Int, val weight: Int, val likes: Long) {
        fun size(): Int = size

        fun weight(): Int = weight

        fun likes(): Long = likes
    }

    class Output {
        lateinit var group: Merger.Group

        lateinit var representative: Merger.Item

        lateinit var text: String

        @JvmField var mode: Int = 0
        @JvmField var size: Int = 0
        @JvmField var weight: Int = 0

        @JvmField var likes: Long = 0L

        @JvmField var drop: Boolean = false
        @JvmField var clearAnimation: Boolean = false

        constructor(g: Merger.Group, rep: Merger.Item, meta: Meta) {
            group = g
            representative = rep
            text = rep.text()
            mode = rep.mode()
            size = meta.size
            weight = meta.weight()
            likes = meta.likes()
        }
    }

    companion object {
        @JvmStatic fun apply(groups: MutableList<Merger.Group>, metadata: MutableMap<Int, Meta>, options: Merger.Options, stats: Merger.Stats): MutableList<Output> {
            var c: Config = options.config
            var out: MutableList<Output> = ArrayList()
            for (g in groups) {

                var rep: Merger.Item = (if (g.process) g.representative(c) else g.first)
                var meta: Meta? = metadata.get(rep.index())
                var o: Output = Output(g, rep, meta!!)
                if (g.process) {
                    o.text = (if (options.legacy) g.first.text() else g.text(c))
                    var maxMode: Int = o.mode
                    for (peer in g.peers) {

                        var m: Meta? = metadata.get(peer.index())
                        o.weight = maxOf(o.weight, (m)!!.weight())
                        if (((m)!!.size < 30)) {
                            o.size = maxOf(o.size, (m)!!.size)
                        }
                        if ((peer.mode() == 4)) {
                            maxMode = 4
                        } else {
                            if (((peer.mode() == 5) && (maxMode != 4))) {
                                maxMode = 5
                            }
                        }
                    }
                    o.likes = 0
                    for (peer in g.peers) {

                        o.likes = saturatingAdd(o.likes, maxOf(0, (metadata.get(peer.index()))!!.likes()))
                    }
                    if ((c.b("MODE_ELEVATION") && (o.mode != 7))) {
                        o.mode = maxMode
                    }
                    if ((options.count() && (g.count > c.n("MARK_THRESHOLD")))) {
                        var mark: String = mark(g.count, c)
                        if (options.legacy) {
                            mark = ((" [×" + g.count) + "]")
                        }
                        o.text = (if (c.s("DANMU_MARK").equals("prefix")) (mark + o.text) else (o.text + mark))
                        o.clearAnimation = true
                    }
                    if ((c.b("ENLARGE") && (g.count > 5))) {
                        var originalSize: Int = o.size
                        o.size = maxOf(originalSize, minOf(c.n("MAX_FONT"), Math.ceil(o.size * Math.log(g.count.toDouble()) / Math.log(5.0)).toInt()))
                        if ((o.size > originalSize)) {
                            stats.enlarged++
                        }
                    }
                }
                out.add(o)
            }
            out.sortWith(Comparator.comparingInt(lambda@ { o -> o.representative.time() }))
            var weightDistribution: DoubleArray = DoubleArray(12)
            for (o in out) {

                weightDistribution[clampWeight(o.weight)]++
            }
            run {
                var i: Int = 1
                while ((i <= 11)) {
                    weightDistribution[i] /= maxOf(1, out.size)
                    weightDistribution[i] += weightDistribution[(i - 1)]
                    weightDistribution[i - 1] = Math.pow((weightDistribution[i - 1] + weightDistribution[i]) / 2, 3.0)
                    i++
                }
            }
            var active: ArrayDeque<DoubleArray> = ArrayDeque()
            var density: Double = 0.0
            for (o in out) {

                var time: Int = o.representative.time()
                while ((!active.isEmpty() && (time > active.peekFirst()[0]))) {
                    density -= active.removeFirst()[1]
                }
                var dv: Double = density(o.text, o.size)
                if (o.group.process) {
                    var threshold: Int = c.n("DROP_THRESHOLD")
                    if (((threshold > 0) && (density > threshold))) {
                        var rate: Double = (((((((density - threshold)) / threshold) + .25) - (weightDistribution[(clampWeight(o.weight) - 1)] / 4)) - (((Math.sqrt((o.group.count).toDouble()) - 1)) / 5)) - (Math.sqrt(o.likes.toDouble()) / 8))
                        if (((rate > 0) && (sample(o) < rate))) {
                            o.drop = true
                            stats.dropped++
                            continue
                        }
                    }
                }
                density += dv
                active.addLast(doubleArrayOf(((time).toDouble() + 5000), dv))
                stats.maxDensity = maxOf(stats.maxDensity, density)
                if (!o.group.process) {
                    continue
                }
                if (((c.n("SHRINK_THRESHOLD") > 0) && (density > c.n("SHRINK_THRESHOLD")))) {
                    var rate: Double = minOf(Math.pow((density / c.n("SHRINK_THRESHOLD")), .35), 1.732)
                    o.size = maxOf(8, (((o.size / rate))).toInt())
                    stats.shrunk++
                }
                if ((((c.n("SCROLL_THRESHOLD") > 0) && (((o.mode == 4) || (o.mode == 5)))) && (width(o.text, o.size) > c.n("SCROLL_THRESHOLD")))) {
                    o.text = (((if ((o.mode == 4)) "↓" else "↑")) + o.text)
                    o.mode = 1
                    stats.scrolled++
                }
                if (c.b("TAKEOVER_AIJUDGE")) {
                    o.weight = maxOf(o.weight, 10)
                }
            }
            out.removeIf(lambda@ { o -> o.drop })
            stats.output = out.size
            return out
        }

        @JvmStatic private fun saturatingAdd(a: Long, b: Long): Long {
            return (if (((Long.MAX_VALUE - a) < b)) Long.MAX_VALUE else (a + b))
        }

        @JvmStatic private fun clampWeight(n: Int): Int {
            return maxOf(1, minOf(11, n))
        }

        @JvmStatic private fun sample(o: Output): Double {
            var x: Long = 0xcbf29ce484222325UL.toLong()
            var s: String = "${o.representative.time()}:${o.text}"
            for (ch in s.toCharArray()) {

                x = x xor (ch).toLong()
                x *= 0x100000001b3L
            }
            return (((x ushr 11)) * 1.1102230246251565e-16)
        }

        @JvmStatic fun mark(count: Int, c: Config): String {
            return when (c.s("MARK_STYLE")) {
                "x" -> (("[x" + count) + "]")
                "multiply" -> (("[×" + count) + "]")
                "square" -> (("[" + count) + "]")
                "round" -> (("(" + count) + ")")
                "subscript" -> mark(count, true)
                else -> throw IllegalArgumentException("未知标记样式")
            }
        }

        @JvmStatic fun markExample(c: Config): String {
            var marker: String = mark(3, c)
            return when (c.s("DANMU_MARK")) {
                "prefix" -> (marker + "这段好看")
                "suffix" -> ("这段好看" + marker)
                else -> "这段好看"
            }
        }

        @JvmStatic fun mark(count: Int, sub: Boolean): String {
            if (!sub) {
                return (("[x" + count) + "]")
            }
            var s: StringBuilder = StringBuilder("₍")
            for (ch in Integer.toString(count).toCharArray()) {

                s.append((((('₀' + (ch).toInt()) - '0'))).toChar())
            }
            return s.append('₎').toString()
        }

        @JvmStatic fun width(text: String, size: Int): Double {
            var units: Double = 0.0
            for (cp in text.codePoints().toArray()) {

                units += (if ((((cp <= 126) || ((if (cp <= Char.MAX_VALUE.code) "₍₀₁₂₃₄₅₆₇₈₉₎↓↑".indexOf(cp.toChar()) else -1) >= 0)))) .5 else 1.0)
            }
            return (units * size)
        }

        @JvmStatic fun density(text: String, size: Int): Double {
            return (Math.sqrt(width(text, 1)) * Math.pow(maxOf(.7, minOf((size / 25.0), 2.5)), 1.5))
        }
    }
}
