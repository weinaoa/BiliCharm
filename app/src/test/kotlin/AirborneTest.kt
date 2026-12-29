import com.weinaoa.bilicharm.AirborneTime
import com.weinaoa.bilicharm.AirbornePoint

/**

 * Timestamp examples and false positives, independent of the Android renderer.

 */
class AirborneTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun time(text: String, seconds: Int) {
            var match = AirborneTime.find(text)
            if (((match == null) || (match.seconds() != seconds))) {
                throw AssertionError(((text + " -> ") + match))
            }
            checks++
        }

        @JvmStatic fun skip(text: String?) {
            if ((AirborneTime.find(text) != null)) {
                throw AssertionError(("false positive: " + text))
            }
            checks++
        }

        @JvmStatic fun main(args: Array<String>) {
            val core = Any()
            val item = Any()
            val point = AirbornePoint(core, item, 12_345, 75_000)
            check(point.resolve(core, item, 75_000) == 12_345)
            check(AirbornePoint(core, item, 0, 75_000).resolve(core, item, 75_000) == 0)
            check(point.resolve(Any(), item, 75_000) == null)
            check(point.resolve(core, Any(), 75_000) == null)
            check(point.resolve(core, null, 75_000) == null)
            check(point.resolve(core, item, 80_000) == null)
            check(AirbornePoint(core, item, -1, 75_000).resolve(core, item, 75_000) == null)
            check(AirbornePoint(core, item, 75_000, 75_000).resolve(core, item, 75_000) == null)
            checks += 8
            time("4.12", 252)
            time("空降 01:23", 83)
            time("空降到1：23", 83)
            time("1:02:03", 3723)
            time("一小时二分三秒", 3723)
            time("三分十六秒", 196)
            time("十二分三十秒", 750)
            time("两分三十秒", 150)
            time("3,17", 197)
            time("3。17", 197)
            time("3，17", 197)
            time("空降到412", 252)
            time("跳到0317", 197)
            time("00:00", 0)
            time("1:59:59", 7199)
            time("120:05", 7205)
            for (text in arrayOf("233", "2333", "1080P", "RTX4090", "2026年", "2025的第一波", "3000人", "412个赞", "3.14万", "4.12%", "1:60", "24:00:00", "1:99:00", "4.1", "12345", "abcdef", "1:23 2:34", "4.12 和 5.13", "一个小时", "-")) {
                skip(text)
            }
            skip(null)
            skip("1".repeat(2001))
            var text: String = "开始 空降 4.12 后继续"
            var m = AirborneTime.find(text)
            var decorated: String = AirborneTime.underline(text, m!!)
            if (!AirborneTime.clean(decorated).equals(text)) {
                throw AssertionError("round trip")
            }
            checks++
            if ((!decorated.startsWith("开始 空降 ") || !decorated.endsWith(" 后继续"))) {
                throw AssertionError("changed surrounding text")
            }
            checks++
            skip(decorated)
            time(AirborneTime.clean(decorated)!!, 252)
            System.out.println((("PASS " + checks) + " airborne checks"))
        }
    }
}
