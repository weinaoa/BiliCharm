/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.util.regex.*

/**

 * Conservative adaptation of Bilibili Evolved's airborne timestamp recognition.

 */
class AirborneTime {
    data class Match(val seconds: Int, val start: Int, val end: Int) {
        fun seconds(): Int = seconds

        fun start(): Int = start

        fun end(): Int = end
    }

    constructor() {

    }

    companion object {
        private val NUM: String = "[0-9零一二三四五六七八九十两]+"

        private val SEPARATED: Pattern = Pattern.compile((((((("(" + NUM) + ")\\s*(小时|[:：时分.,。，])\\s*(") + NUM) + ")(?:\\s*([:：分.,。，])\\s*(") + NUM) + "))?"))

        private val COMPACT: Pattern = Pattern.compile("[0-9]{3,4}")

        private val COUNT: Pattern = Pattern.compile("^\\s*(?:[%％+＋]|[wWkK万千百亿人位名个赞倍元年]|的第|年第|波|批)")

        @JvmStatic fun number(text: String?): Int {
            if (((text == null) || ((text)!!.length > 6))) {
                return -1
            }
            var ten: Int = (text)!!.indexOf('十')
            var digits: String = "零一二三四五六七八九"
            if ((ten >= 0)) {
                if (((((text)!!.indexOf('十', (ten + 1)) >= 0) || (ten > 1)) || (((text)!!.length - ten) > 2))) {
                    return -1
                }
                var a: Int = (if ((ten == 0)) 1 else digits.indexOf((text)!![0]))
                var b: Int = (if ((ten == ((text)!!.length - 1))) 0 else digits.indexOf((text)!![(ten + 1)]))
                return (if (((a < 0) || (b < 0))) -1 else ((a * 10) + b))
            }
            var value: StringBuilder = StringBuilder()
            for (c in (text)!!.toCharArray()) {
                var c = c
                if ((c == '两')) {
                    c = '二'
                }
                var n: Int = digits.indexOf(c)
                value.append((if ((n < 0)) c else ((('0' + n))).toChar()))
            }
            try {
                return Integer.parseInt(value.toString())
            } catch (e: NumberFormatException) {
                return -1
            }
        }

        @JvmStatic private fun boundary(text: String, start: Int, end: Int): Boolean {
            return (((((start == 0) || !Character.isLetterOrDigit((text)!![(start - 1)])) || ((text)!![(start - 1)] > 127.toChar()))) && (((end == (text)!!.length) || !isAsciiWord((text)!![end]))))
        }

        @JvmStatic private fun isAsciiWord(c: Char): Boolean {
            return ((c < 128.toChar()) && Character.isLetterOrDigit(c))
        }

        @JvmStatic private fun suffix(text: String, end: Int): Boolean {
            return COUNT.matcher((text)!!.substring(end)).find()
        }

        @JvmStatic private fun decimal(value: String?): Boolean {
            return ((value != null) && ".,。，".contains(value))
        }

        @JvmStatic fun find(input: String?): Match? {
            if ((((input == null) || ((input)!!.length > 2000)) || ((input)!!.indexOf('\u0332') >= 0))) {
                return null
            }
            var text: String = input
            var m: Matcher = SEPARATED.matcher(text)
            var candidate: Match? = null
            while (m.find()) {
                if ((!boundary(text, m.start(), m.end()) || suffix(text, m.end()))) {
                    continue
                }
                var a: Int = number(m.group(1))
                var b: Int = number(m.group(3))
                var c: Int = number(m.group(5))
                if (((a < 0) || (b < 0))) {
                    continue
                }
                if ((decimal(m.group(2)) && (((m.group(3).length != 2) || (((c >= 0) && (m.group(5).length != 2))))))) {
                    continue
                }
                var seconds: Int = 0
                if ((c >= 0)) {
                    if (((((b >= 60) || (c >= 60)) || (a > 23)) || (decimal(m.group(4)) && (m.group(5).length != 2)))) {
                        continue
                    }
                    seconds = (((a * 3600) + (b * 60)) + c)
                } else {
                    if (((((b >= 60) || (a > 1439)) || m.group(2).equals("小时")) || m.group(2).equals("时"))) {
                        continue
                    }
                    seconds = ((a * 60) + b)
                }
                if ((candidate != null)) {
                    return null
                }
                candidate = Match(seconds, m.start(), m.end())
            }
            if ((candidate != null)) {
                return candidate
            }
            m = COMPACT.matcher(text)
            while (m.find()) {
                var raw: String = m.group()
                if ((((raw.equals("233") || raw.equals("2333")) || !boundary(text, m.start(), m.end())) || suffix(text, m.end()))) {
                    continue
                }
                var second: Int = Integer.parseInt(raw.substring((raw.length - 2)))
                if ((second >= 60)) {
                    continue
                }
                if ((candidate != null)) {
                    return null
                }
                candidate = Match(((Integer.parseInt(raw.substring(0, (raw.length - 2))) * 60) + second), m.start(), m.end())
            }
            return candidate
        }

        @JvmStatic fun clean(text: String?): String? {
            return (if ((text == null)) null else (text)!!.replace("\u0332", ""))
        }

        @JvmStatic fun underline(text: String, match: Match): String {
            var out: StringBuilder = StringBuilder()
            run {
                var i: Int = 0
                while ((i < (text)!!.length)) {
                    out.append((text)!![i])
                    if ((((i >= match.start) && (i < match.end)) && !Character.isWhitespace((text)!![i]))) {
                        out.append('\u0332')
                    }
                    i++
                }
            }
            return out.toString()
        }
    }
}
