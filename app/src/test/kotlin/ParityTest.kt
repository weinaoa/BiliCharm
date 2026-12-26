import com.weinaoa.bilicharm.*
import java.util.*

class ParityTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(value: Boolean, label: String) {
            checks++
            if (!value) {
                throw AssertionError(label)
            }
        }

        @JvmStatic fun item(i: Int, time: Int, mode: Int, pool: Int, text: String): Merger.Item {
            return Merger.Item(i, time, mode, pool, text)
        }

        @JvmStatic fun run(c: Config, vararg items: Merger.Item): Merger.Result {
            return Merger.run(items.toMutableList(), Merger.Options(c))
        }

        @JvmStatic fun browser(): Config {
            return Config(mutableMapOf(
                "ENABLED" to true,
                "FUZZY" to true,
                "THRESHOLD" to 30,
                "TRIM_PINYIN" to true,
                "TRIM_ENDING" to true,
                "TRIM_SPACE" to true,
                "TRIM_WIDTH" to true,
                "CROSS_MODE" to true,
                "PROC_TYPE4" to true,
                "PROC_TYPE7" to true,
                "FORCELIST" to "^23{2,}\$ => 23333\n^6{3,}\$ => 66666",
                "FORCELIST_CONTINUE_ON_MATCH" to true,
                "DANMU_MARK" to "prefix",
                "MARK_STYLE" to "subscript",
                "ENLARGE" to true,
                "MAX_FONT" to 80,
                "REPRESENTATIVE_PERCENT" to 20,
                "MODE_ELEVATION" to true,
                "SCROLL_THRESHOLD" to 1200,
            ))
        }

        @JvmStatic fun exact(): Config {
            return browser().with("FUZZY", false)
        }

        @JvmStatic fun display(r: Merger.Result, c: Config): MutableList<Display.Output> {
            var meta: MutableMap<Int, Display.Meta> = HashMap()
            for (g in r.groups()) {
                for (p in g.peers) {
                    meta.put(p.index(), Display.Meta(25, (p.index() + 1), 2))
                }
            }
            return Display.apply(r.groups(), meta, Merger.Options(c), r.stats())
        }

        @JvmStatic fun main(args: Array<String>) {
            var c: Config = exact()
            check((Config.FIELDS.size == 114), "schema option count")
            check(!Config().b("HOME_RECOMMENDATION_HISTORY"), "home recommendation history defaults off")
            check(!Config().b("STORY_DISABLE_LONG_PRESS_MENU"), "Story long-press menu stays available by default")
            check(!Config().b("LIVE_DISABLE_MORE_DRAWER"), "live recommendation drawer opt-in")
            check(Config().s("APP_THEME").equals("system"), "default system theme")
            check(Config(mutableMapOf("DANMU_SUBSCRIPT" to false)).s("MARK_STYLE").equals("x"), "old config marker migration")
            check(Config(mutableMapOf("MARK_STYLE" to "auto", "DANMU_SUBSCRIPT" to true)).s("MARK_STYLE").equals("subscript"), "migrate old subscript")
            check(Config(mutableMapOf("MARK_STYLE" to "round", "DANMU_SUBSCRIPT" to false)).s("MARK_STYLE").equals("round"), "explicit style preserved")
            var styles: Array<String> = arrayOf("x", "multiply", "square", "round", "subscript")
            var marks: Array<String> = arrayOf("[x3]", "[×3]", "[3]", "(3)", "₍₃₎")
            run {
                var i: Int = 0
                while ((i < styles.size)) {
                    var style: Config = exact().with("MARK_STYLE", styles[i])
                    var group = run(style, item(0, 0, 1, 0, "好看"), item(1, 1000, 1, 0, "好看"), item(2, 2000, 1, 0, "好看"))
                    check((display(group, style).get(0))!!.text.equals((marks[i] + "好看")), ("prefix style " + styles[i]))
                    check((display(group, style.with("DANMU_MARK", "suffix")).get(0))!!.text.equals(("好看" + marks[i])), ("suffix style " + styles[i]))
                    check((display(group, style.with("DANMU_MARK", "off")).get(0))!!.text.equals("好看"), ("off style " + styles[i]))
                    check(Display.markExample(style).equals((marks[i] + "这段好看")), ("preview style " + styles[i]))
                    i++
                }
            }
            check(Display.mark(12, exact().with("MARK_STYLE", "round")).equals("(12)"), "multi digit marker")
            check(Display.mark(3, Config(mutableMapOf("MARK_STYLE" to "auto", "DANMU_SUBSCRIPT" to false))).equals("[x3]"), "old standard marker preserved")
            for (key in arrayOf("MARK_STYLE", "APP_THEME")) {
                var invalid: Boolean = false
                try {
                    Config().with(key, "invalid")
                } catch (e: IllegalArgumentException) {
                    invalid = true
                }
                check(invalid, ("reject bad enum " + key))
            }
            check((run(c.with("THRESHOLD", -1), item(0, 0, 1, 0, "x"), item(1, 0, 1, 0, "x")).groups().size == 2), "minus-one disables grouping")
            check(!Merger.similar("甲乙", "丙丁", c.with("MAX_DIST", 0).with("MAX_COSINE", 1000)), "browser cosine disable value")
            check(Merger.normalize("好 看  ！", c).equals("好看"), "space and ending")
            check(Merger.normalize("ａｂ１２", c).equals("ab12"), "width table")
            check(Merger.normalize("好看！", c.with("TRIM_ENDING", false)).equals("好看！"), "ending toggle")
            check(Merger.normalize("ａｂ", c.with("TRIM_WIDTH", false)).equals("ａｂ"), "width toggle")
            check(Merger.normalize("好 看", c.with("TRIM_SPACE", false)).equals("好 看"), "space toggle")
            check(Merger.similar("你好", "你号", browser().with("MAX_DIST", 1).with("MAX_COSINE", 101)), "upstream pinyin dictionary")
            check(!Merger.similar("你好", "你号", browser().with("TRIM_PINYIN", false).with("MAX_DIST", 1).with("MAX_COSINE", 101)), "pinyin toggle")
            check(Merger.similar("甲乙丙", "丙乙甲", browser().with("TRIM_PINYIN", false).with("MAX_DIST", 1).with("MAX_COSINE", 101)), "bag-distance upstream behavior")
            check(!Merger.similar("甲乙", "丙丁", browser().with("MAX_DIST", 0).with("MAX_COSINE", 101)), "disable both heuristics")
            check(!Merger.similar("今天真的是很好看", "今天真的是不好看", Config().with("SAFE_FUZZY", true)), "safe negation")
            var r = run(c, item(0, 0, 1, 0, "666"), item(1, 1000, 1, 0, "6666666"))
            check(((r.groups().size == 1) && (r.groups().get(0))!!.text(c).equals("66666")), "force rules merge")
            r = run(c, item(0, 0, 1, 0, "666"))
            check((r.groups().get(0))!!.text(c).equals("666"), "single replacement off")
            c = c.with("FORCELIST_APPLY_SINGULAR", true)
            r = run(c, item(0, 0, 1, 0, "666"))
            check((r.groups().get(0))!!.text(c).equals("66666"), "single replacement on")
            c = exact().with("FORCELIST", "^(a)(b)\$ => \$2\$1\$\$\$&").with("FORCELIST_APPLY_SINGULAR", true)
            r = run(c, item(0, 0, 1, 0, "ab"))
            check((r.groups().get(0))!!.text(c).equals("ba\$ab"), "JS replacement groups")
            c = exact().with("FORCELIST", "a => b\nb => c").with("FORCELIST_APPLY_SINGULAR", true)
            check((run(c, item(0, 0, 1, 0, "a")).groups().get(0))!!.text(c).equals("c"), "rule chain")
            c = c.with("FORCELIST_CONTINUE_ON_MATCH", false)
            check((run(c, item(0, 0, 1, 0, "a")).groups().get(0))!!.text(c).equals("b"), "rule stop")
            c = exact().with("WHITELIST", "保留")
            r = run(c, item(0, 0, 1, 0, "保留"), item(1, 1000, 1, 0, "保留"))
            check(((r.groups().size == 2) && (r.stats().whitelisted == 2)), "whitelist")
            c = c.with("BLACKLIST", "literal:保留")
            r = run(c, item(0, 0, 1, 0, "保留"))
            check((r.groups().isEmpty() && (r.stats().blacklisted == 1)), "blacklist precedence")
            r = run(exact().with("PROC_TYPE4", false).with("BLACKLIST", ".*"), item(0, 0, 4, 0, "protected"))
            check((r.groups().size == 1), "ignored type bypasses blacklist")
            r = run(exact(), item(0, 0, 1, 0, "x"), item(1, 1000, 5, 0, "x"))
            check((r.groups().size == 1), "cross mode on")
            r = run(exact().with("CROSS_MODE", false), item(0, 0, 1, 0, "x"), item(1, 1000, 5, 0, "x"))
            check((r.groups().size == 2), "cross mode off")
            r = run(exact(), item(0, 0, 1, 0, "x"), item(1, 1000, 7, 0, "x"))
            check((r.groups().size == 2), "special isolation")
            r = run(exact().with("PROC_POOL1", true), item(0, 0, 1, 1, "x"), item(1, 1000, 1, 1, "x"))
            check((r.groups().size == 1), "subtitle opt in")
            r = run(exact(), item(0, 0, 8, 0, "x"), item(1, 1000, 9, 0, "x"))
            check(((r.groups().size == 2) && !(r.groups().get(0))!!.process), "script and BAS retained")
            c = exact()
            r = run(c, item(0, 0, 1, 0, "好看"), item(1, 1000, 5, 0, "好看"), item(2, 2000, 4, 0, "好看"))
            var d = display(r, c).get(0)
            check((((d.mode == 4) && (d.likes == 6L)) && (d.weight == 3)), "mode elevation and metadata")
            check(d.text.equals("₍₃₎好看"), "subscript prefix")
            c = c.with("MARK_STYLE", "x").with("DANMU_MARK", "suffix")
            check((display(r, c).get(0))!!.text.equals("好看[x3]"), "regular suffix")
            check((display(r, c.with("MARK_THRESHOLD", 3)).get(0))!!.text.equals("好看"), "strict marker threshold")
            check(((display(r, c.with("REPRESENTATIVE_PERCENT", 100)).get(0))!!.representative.index() == 2), "representative percentile")
            c = exact().with("SCROLL_THRESHOLD", 20)
            r = run(c, item(0, 0, 5, 0, "长长长长长"))
            d = display(r, c).get(0)
            check(((d.mode == 1) && d.text.startsWith("↑")), "fixed to scrolling")
            c = exact().with("TAKEOVER_AIJUDGE", true)
            check(((display(run(c, item(0, 0, 1, 0, "a")), c).get(0))!!.weight == 10), "AI weight floor")
            c = exact().with("SHRINK_THRESHOLD", 1)
            r = run(c, item(0, 0, 1, 0, "长长长长长"))
            check((((display(r, c).get(0))!!.size < 25) && (r.stats().shrunk == 1)), "density shrink")
            c = exact()
            var many: MutableList<Merger.Item> = ArrayList()
            run {
                var i: Int = 0
                while ((i < 20)) {
                    many.add(item(i, (i * 10), 1, 0, "热门"))
                    i++
                }
            }
            r = Merger.run(many, Merger.Options(c))
            check(((display(r, c).get(0))!!.size > 25), "popular enlarge")
            var largeFont: MutableMap<Int, Display.Meta> = HashMap()
            for (i in many) {
                largeFont.put(i.index(), Display.Meta(100, 1, 0))
            }
            check(((Display.apply(r.groups(), largeFont, Merger.Options(c), r.stats()).get(0))!!.size == 100), "enlarge cap does not shrink already-large text")
            c = exact().with("DROP_THRESHOLD", 1).with("FORCELIST", "")
            many.clear()
            run {
                var i: Int = 0
                while ((i < 100)) {
                    many.add(item(i, i, 1, 0, ("unique" + i)))
                    i++
                }
            }
            r = Merger.run(many, Merger.Options(c))
            var a = display(r, c)
            var b = display(Merger.run(many, Merger.Options(c)), c)
            check(((a.size < 100) && (a.size == b.size)), "deterministic density drop")
            var rejected: Boolean = false
            try {
                c.with("WHITELIST", "[")
            } catch (e: IllegalArgumentException) {
                rejected = true
            }
            check(rejected, "invalid regex rejected")
            rejected = false
            try {
                c.with("THRESHOLD", 999)
            } catch (e: IllegalArgumentException) {
                rejected = true
            }
            check(rejected, "out of range rejected")
            rejected = false
            try {
                c.with("FORCELIST", "x => \$2")
            } catch (e: IllegalArgumentException) {
                rejected = true
            }
            check(rejected, "invalid group rejected")
            c = exact().with("FUZZY", true).with("MAX_DIST", 0).with("MAX_COSINE", 101).with("CANDIDATE_LIMIT", 32).with("FORCELIST", "")
            r = Merger.run(many, Merger.Options(c))
            check(((r.stats().candidateLimited > 0) && (r.groups().size == 100)), "bounded fuzzy work")
            System.out.println((("PASS " + checks) + " parity and display checks"))
        }
    }
}
