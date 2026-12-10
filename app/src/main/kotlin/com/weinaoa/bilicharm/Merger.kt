/* SPDX-License-Identifier: GPL-3.0-or-later
 * Adapted from xmcp/pakku.js combine_worker.ts and similarity/repo-cpp/src/main.cpp.
 */
package com.weinaoa.bilicharm

import java.io.*
import java.util.*
import java.util.regex.*

class Merger {
    data class Item(val index: Int, val time: Int, val mode: Int, val pool: Int, val text: String) {
        fun index(): Int = index

        fun time(): Int = time

        fun mode(): Int = mode

        fun pool(): Int = pool

        fun text(): String = text
    }

    class Options {
        lateinit var config: Config

        @JvmField var legacy: Boolean = false

        constructor(c: Config) {
            config = c
            legacy = false
        }

        constructor(enabled: Boolean, fuzzy: Boolean, count: Boolean, windowMs: Int) {
            config = Config.conservative().with("ENABLED", enabled).with("FUZZY", fuzzy).with("DANMU_MARK", (if (count) "suffix" else "off")).with("THRESHOLD", (windowMs / 1000))
            legacy = true
        }

        fun enabled(): Boolean {
            return config.b("ENABLED")
        }

        fun fuzzy(): Boolean {
            return config.b("FUZZY")
        }

        fun count(): Boolean {
            return !config.s("DANMU_MARK").equals("off")
        }

        fun windowMs(): Int {
            return (config.n("THRESHOLD") * 1000)
        }

        companion object {
            @JvmStatic fun defaults(): Options {
                return Options(true, false, true, 20000)
            }
        }
    }

    class Group {
        lateinit var first: Item

        @JvmField val peers: MutableList<Item> = ArrayList()

        @JvmField var process: Boolean = false

        lateinit var normalized: String

        @JvmField var signature: Signature? = null

        private val frequencies: MutableMap<String, Int> = LinkedHashMap()

        @JvmField val keys: MutableList<String> = ArrayList()

        @JvmField var count: Int = 1

        @JvmField var forced: Boolean = false

        constructor(i: Item, text: String, process: Boolean, forced: Boolean) {
            first = i
            normalized = text
            this.process = process
            this.forced = forced
            peers.add(i)
            frequencies.put(text, 1)
        }

        fun signature(): Signature {
            if ((signature == null)) {
                signature = Signature(normalized)
            }
            return signature!!
        }

        fun add(i: Item, text: String) {
            peers.add(i)
            count++
            frequencies.merge(text, 1, { a, b -> a + b })
        }

        fun representative(c: Config): Item {
            return peers.get(minOf((peers.size - 1), ((peers.size * c.n("REPRESENTATIVE_PERCENT")) / 100)))
        }

        fun text(c: Config): String {
            if ((!process || (((count == 1) && !((forced && c.b("FORCELIST_APPLY_SINGULAR"))))))) {
                return first.text()
            }
            var max: Int = Collections.max(frequencies.values)
            var choices: MutableList<String> = ArrayList()
            for (e in frequencies.entries) {

                if ((e.value == max)) {
                    choices.add(e.key)
                }
            }
            choices.sortWith(Comparator.comparingInt(String::length))
            return choices.get((choices.size / 2))
        }
    }

    class Stats {
        @JvmField var input: Int = 0
        @JvmField var output: Int = 0
        @JvmField var merged: Int = 0
        @JvmField var blacklisted: Int = 0
        @JvmField var whitelisted: Int = 0
        @JvmField var ignored: Int = 0
        @JvmField var forced: Int = 0
        @JvmField var maxCombo: Int = 0
        @JvmField var candidateLimited: Int = 0
        @JvmField var dropped: Int = 0
        @JvmField var enlarged: Int = 0
        @JvmField var shrunk: Int = 0
        @JvmField var scrolled: Int = 0

        @JvmField var maxDensity: Double = 0.0

        @JvmField var elapsedMs: Long = 0L
    }

    data class Result(val groups: MutableList<Group>, val stats: Stats) {
        fun groups(): MutableList<Group> = groups

        fun stats(): Stats = stats
    }

    class Signature {
        lateinit var text: String
        lateinit var digits: String
        lateinit var negations: String

        lateinit var chars: MutableMap<Int, Int>

        @JvmField var py: MutableMap<Int, Int>? = null
        @JvmField var gram: MutableMap<Int, Int>? = null

        constructor(s: String) {
            text = s
            chars = bag(s)
            digits = s.replace(Regex("[^0-9]"), "")
            negations = s.replace(Regex("[^不没无未非别莫勿否]"), "")
        }

        fun pinyin(): MutableMap<Int, Int> {
            if ((py == null)) {
                var p: StringBuilder = StringBuilder()
                for (ch in text.toCharArray()) {

                    var v: Int = PINYIN[(ch).toInt()]
                    if ((v == 0)) {
                        p.append((if (((ch >= 'A') && (ch <= 'Z'))) (((ch + 32))).toChar() else ch))
                    } else {
                        p.append((((0xe000 + ((v shr 8))))).toChar())
                        if ((((v and 255)) != 0)) {
                            p.append((((0xe000 + ((v and 255))))).toChar())
                        }
                    }
                }
                py = bag(p.toString())
            }
            return py!!
        }

        fun grams(): MutableMap<Int, Int> {
            if ((gram == null)) {
                gram = HashMap()
                if (!text.isEmpty()) {
                    var prev: Int = (text[(text.length - 1)].code % 1007)
                    for (ch in text.toCharArray()) {

                        var cur: Int = (ch.code % 1007)
                        (gram)!!.merge(((prev * 1007) + cur), 1, { a, b -> a + b })
                        prev = cur
                    }
                }
            }
            return gram!!
        }
    }

    companion object {
        private val ENDINGS: String = ".。,，/?？!！…~～@^、+=-_♂♀ "

        private val PINYIN: IntArray = loadPinyin()

        @JvmStatic private fun loadPinyin(): IntArray {
            var table: IntArray = IntArray(65536)
            Merger::class.java.getResourceAsStream("/pakku-pinyin.bin").use { raw ->
                try {
                    if ((raw == null)) {
                        throw IllegalStateException("Missing pakku-pinyin.bin")
                    }
                    var `in`: DataInputStream = DataInputStream(raw)
                    while (true) {
                        try {
                            var c: Int = `in`.readUnsignedShort()
                            table[c] = (((`in`.readUnsignedByte() shl 8)) or `in`.readUnsignedByte())
                        } catch (end: EOFException) {
                            break
                        }
                    }
                } catch (e: IOException) {
                    throw IllegalStateException(e)
                }
            }
            return table
        }

        @JvmStatic fun normalize(input: String): String {
            return normalize(input, Config.conservative())
        }

        @JvmStatic fun normalize(input: String, c: Config): String {
            var s: String = input.replace("\r", "").replace("\n", "").replace("\t", "").trim()
            if (c.b("TRIM_ENDING")) {
                var end: Int = s.length
                while (((end > 0) && (ENDINGS.indexOf(s[(end - 1)]) >= 0))) {
                    end--
                }
                if ((end > 0)) {
                    s = s.substring(0, end)
                }
            }
            if (c.b("TRIM_WIDTH")) {
                var out: StringBuilder = StringBuilder()
                for (x in s.toCharArray()) {
                    var x = x
                    if ((x == '　')) {
                        x = ' '
                    } else {
                        if (((x >= '！') && (x <= '～'))) {
                            x = (((x.code - 0xfee0))).toChar()
                        }
                    }
                    if ((x == '!')) {
                        x = '！'
                    } else {
                        if ((x == '?')) {
                            x = '？'
                        } else {
                            if ((x == ',')) {
                                x = '，'
                            } else {
                                if ((x == ';')) {
                                    x = '；'
                                } else {
                                    if ((x == ':')) {
                                        x = '：'
                                    }
                                }
                            }
                        }
                    }
                    out.append(x)
                }
                s = out.toString()
            }
            if (c.b("TRIM_SPACE")) {
                s = s.replace(Regex("[ 　]+"), " ").replace(Regex("([\\u3000-\\u9FFF\\uFF00-\\uFFEF]) (?=[\\u3000-\\u9FFF\\uFF00-\\uFFEF])"), "\$1")
            }
            return s
        }

        @JvmStatic fun merge(input: MutableList<Item>, options: Options): MutableList<Group> {
            return run(input, options).groups()
        }

        @JvmStatic fun run(input: MutableList<Item>, options: Options): Result {
            var c: Config = options.config
            var stats: Stats = Stats()
            stats.input = input.size
            var sorted: MutableList<Item> = ArrayList(input)
            sorted.sortWith(compareBy<Item> { it.time() }.thenBy { it.index() })
            var result: MutableList<Group> = ArrayList()
            var exact: MutableMap<String, Group> = HashMap()
            var active: ArrayDeque<Group> = ArrayDeque()
            var white: MutableList<Pattern> = Config.patterns(c.s("WHITELIST"))
            var black: MutableList<Pattern> = Config.patterns(c.s("BLACKLIST"))
            var rules: MutableList<Config.Rule> = Config.rules(c.s("FORCELIST"))
            for (item in sorted) {

                var eligible: Boolean = ((((options.enabled() && (item.text().length <= 500)) && !item.text().isEmpty()) && (((item.pool() == 0) || ((item.pool() == 1) && c.b("PROC_POOL1"))))) && ((((((((item.mode() == 1) || (item.mode() == 2)) || (item.mode() == 3)) || (item.mode() == 5)) || (item.mode() == 6)) || ((item.mode() == 4) && c.b("PROC_TYPE4"))) || ((item.mode() == 7) && c.b("PROC_TYPE7")))))
                if (!eligible) {
                    stats.ignored++
                    result.add(Group(item, item.text(), false, false))
                    continue
                }
                if (matches(black, item.text())) {
                    stats.blacklisted++
                    continue
                }
                if (matches(white, item.text())) {
                    stats.whitelisted++
                    result.add(Group(item, item.text(), false, false))
                    continue
                }
                while ((!active.isEmpty() && (((item.time()).toLong() - active.peekFirst().first.time()) > options.windowMs()))) {
                    var old: Group = active.removeFirst()
                    for (k in old.keys) {

                        exact.remove(k, old)
                    }
                    old.signature = null
                }
                var text: String = normalize(item.text(), c)
                var forced: Boolean = false
                for (rule in rules) {

                    var m: Matcher = rule.pattern().matcher(text)
                    if (m.find()) {
                        text = replace(m, rule.replacement(), text)
                        forced = true
                        if (!c.b("FORCELIST_CONTINUE_ON_MATCH")) {
                            break
                        }
                    }
                }
                if (forced) {
                    stats.forced++
                }
                var key: String = key(item.mode(), text, c)
                var match: Group? = exact.get(key)
                if (((match == null) && options.fuzzy())) {
                    var signature: Signature = Signature(text)
                    var budget: Int = c.n("CANDIDATE_LIMIT")
                    for (candidate in active) {

                        if ((budget-- == 0)) {
                            stats.candidateLimited++
                            break
                        }
                        if ((compatible(item.mode(), candidate.first.mode(), c) && similar(signature, candidate.signature(), c))) {
                            match = candidate
                            break
                        }
                    }
                }
                if ((match != null)) {
                    (match)!!.add(item, text)
                    if (!exact.containsKey(key)) {
                        exact.put(key, match)
                        (match)!!.keys.add(key)
                    }
                    stats.merged++
                } else {
                    var group: Group = Group(item, text, true, forced)
                    result.add(group)
                    active.addLast(group)
                    exact.put(key, group)
                    group.keys.add(key)
                }
            }
            result.sortWith(Comparator.comparingInt(lambda@ { g -> g.first.index() }))
            stats.output = result.size
            for (g in result) {

                stats.maxCombo = maxOf(stats.maxCombo, g.count)
                g.signature = null
            }
            return Result(result, stats)
        }

        @JvmStatic private fun matches(list: MutableList<Pattern>, text: String): Boolean {
            for (p in list) {

                if (p.matcher(text).find()) {
                    return true
                }
            }
            return false
        }

        @JvmStatic private fun key(mode: Int, text: String, c: Config): String {
            val keyMode = if (mode != 7 && c.b("CROSS_MODE")) 0 else mode
            return "$keyMode:$text"
        }

        @JvmStatic private fun compatible(a: Int, b: Int, c: Config): Boolean {
            return ((a == b) || ((((a != 7) && (b != 7)) && c.b("CROSS_MODE"))))
        }

        /**
         * JS replacement subset used by upstream options: $1..$99, $&, $$, $`, $'.
         */
        @JvmStatic private fun replace(m: Matcher, replacement: String, input: String): String {
            var out: StringBuffer = StringBuffer()
            do {
                var value: StringBuilder = StringBuilder()
                run {
                    var i: Int = 0
                    while ((i < replacement.length)) {
                        var ch: Char = replacement[i]
                        if (((ch == '$') && ((i + 1) < replacement.length))) {
                            var next: Char = replacement[(i + 1)]
                            if ((next == '$')) {
                                value.append('$')
                                i++
                                i++
                                continue
                            }
                            if ((next == '&')) {
                                value.append(m.group())
                                i++
                                i++
                                continue
                            }
                            if ((next == '`')) {
                                value.append(input, 0, m.start())
                                i++
                                i++
                                continue
                            }
                            if ((next == '\'')) {
                                value.append(input, m.end(), input.length)
                                i++
                                i++
                                continue
                            }
                            if (Character.isDigit(next)) {
                                var j: Int = (i + 1)
                                while (((j < replacement.length) && Character.isDigit(replacement[j]))) {
                                    j++
                                }
                                val group: String? = m.group(Integer.parseInt(replacement.substring((i + 1), j)))
                                if ((group != null)) {
                                    value.append(group)
                                }
                                i = (j - 1)
                                i++
                                continue
                            }
                        }
                        value.append(ch)
                        i++
                    }
                }
                m.appendReplacement(out, Matcher.quoteReplacement(value.toString()))
            } while (m.find())
            m.appendTail(out)
            return out.toString()
        }

        @JvmStatic fun similar(a: String, b: String): Boolean {
            return similar(Signature(a), Signature(b), Config.conservative().with("FUZZY", true).with("MAX_DIST", 2).with("MAX_COSINE", 64).with("TRIM_PINYIN", false))
        }

        @JvmStatic fun similar(a: String, b: String, c: Config): Boolean {
            return similar(Signature(a), Signature(b), c)
        }

        @JvmStatic private fun similar(a: Signature, b: Signature, c: Config): Boolean {
            if (a.text.equals(b.text)) {
                return true
            }
            if ((c.b("SAFE_FUZZY") && (((((a.text.length < 6) || (b.text.length < 6)) || !a.digits.equals(b.digits)) || !a.negations.equals(b.negations))))) {
                return false
            }
            var max: Int = c.n("MAX_DIST")
            var len: Int = (a.text.length + b.text.length)
            var min: Int = maxOf(1, (max * 2))
            var d: Int = distance(a.chars, b.chars)
            if (((max > 0) && ((if ((len < min)) (d < ((max * len) / min)) else (d <= max))))) {
                return true
            }
            if ((c.b("TRIM_PINYIN") && (max > 0))) {
                d = distance(a.pinyin(), b.pinyin())
                if ((if ((len < min)) (d < ((max * len) / min)) else (d <= max))) {
                    return true
                }
            }
            var disjoint: Boolean = ((Math.abs((a.text.length - b.text.length)) <= max) && (distance(a.chars, b.chars) >= len))
            return ((!disjoint && (c.n("MAX_COSINE") <= 100)) && (((cosineSquared(a.grams(), b.grams()) * 100) + 1e-9) >= c.n("MAX_COSINE")))
        }

        @JvmStatic private fun bag(s: String): MutableMap<Int, Int> {
            var m: MutableMap<Int, Int> = HashMap()
            for (ch in s.toCharArray()) {

                m.merge((ch).toInt(), 1, { a, b -> a + b })
            }
            return m
        }

        @JvmStatic private fun distance(a: MutableMap<Int, Int>, b: MutableMap<Int, Int>): Int {
            var d: Int = 0
            for (e in a.entries) {

                d += Math.abs((e.value - b.getOrDefault(e.key, 0)))
            }
            for (e in b.entries) {

                if (!a.containsKey(e.key)) {
                    d += e.value
                }
            }
            return d
        }

        @JvmStatic private fun cosineSquared(a: MutableMap<Int, Int>, b: MutableMap<Int, Int>): Double {
            var dot: Double = 0.0
            var aa: Double = 0.0
            var bb: Double = 0.0
            for (e in a.entries) {

                aa += ((e.value).toDouble() * e.value)
                dot += ((e.value).toDouble() * b.getOrDefault(e.key, 0))
            }
            for (v in b.values) {

                bb += ((v).toDouble() * v)
            }
            return (if (((aa == 0.0) || (bb == 0.0))) -1.0 else (((dot * dot) / aa) / bb))
        }
    }
}
