import com.weinaoa.bilicharm.Merger
import java.util.*

open class CoreTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(value: Boolean, name: String) {
            checks++
            if (!value) {
                throw AssertionError(name)
            }
        }

        @JvmStatic fun item(i: Int, t: Int, mode: Int, pool: Int, text: String): Merger.Item {
            return Merger.Item(i, t, mode, pool, text)
        }

        @JvmStatic fun main(args: Array<String>) {
            var defaults = Merger.Options.defaults()
            var input = mutableListOf(item(0, 0, 1, 0, "好看！"), item(1, 1000, 1, 0, "好看"), item(2, 21000, 1, 0, "好看"))
            var result = Merger.merge(input, defaults)
            check(((result.size == 2) && ((result.get(0))!!.count == 2)), "window and punctuation")
            check((input.get(0))!!.text().equals("好看！"), "source preserved")
            check((Merger.merge(mutableListOf(item(0, 0, 1, 0, "一样"), item(1, 0, 5, 0, "一样"), item(2, 0, 7, 0, "一样"), item(3, 0, 1, 1, "一样")), defaults).size == 4), "modes and subtitle pool")
            check((Merger.merge(input, Merger.Options(false, false, true, 20000)).size == 3), "disabled")
            check(Merger.normalize("ＡＢＣ１２３！！").equals("ABC123"), "width")
            check(!Merger.similar("价格是123456元", "价格是123457元"), "different numbers")
            check(!Merger.similar("好看", "难看"), "short comments")
            check(!Merger.similar("我觉得这个真的好看", "我觉得这个真的不好看"), "negation conservative")
            check(Merger.similar("这个视频真的非常好看", "这个视频真的非常好看啊"), "long similar text")
            check(!Merger.normalize("！！！").isEmpty(), "punctuation-only")
            check(((Merger.merge(mutableListOf(item(0, 2000, 1, 0, "x"), item(1, 1000, 1, 0, "x")), defaults).get(0))!!.first.index() == 1), "unsorted earliest representative")
            check(((Merger.merge(input, defaults).get(0))!!.count == 2), "no cross-request state")
            check((Merger.merge(mutableListOf(item(0, 0, 1, 0, "x"), item(1, 20000, 1, 0, "x"), item(2, 20001, 1, 0, "x")), defaults).size == 2), "anchored window no chaining")
            var random: Random = Random(13)
            var large: MutableList<Merger.Item> = ArrayList()
            run {
                var i: Int = 0
                while ((i < 10000)) {
                    large.add(item(i, (i * 30), 1, 0, ("弹幕" + random.nextInt(100))))
                    i++
                }
            }
            var start: Long = System.nanoTime()
            var merged = Merger.merge(large, defaults)
            check((merged.stream().mapToInt(lambda@ { g -> g.count }).sum() == 10000), "count conservation")
            System.out.println((((((("PASS " + checks) + " checks; 10000 comments -> ") + merged.size) + " in ") + (((System.nanoTime() - start)) / 1000000)) + " ms"))
        }
    }
}
