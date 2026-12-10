import com.weinaoa.bilicharm.*

class HomeBarTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(ok: Boolean, message: String) {
            checks++
            if (!ok) {
                throw AssertionError(message)
            }
        }

        @JvmStatic fun offset(top: Int, range: Int, height: Int, expected: Float) {
            check((Math.abs((HomeBarSync.translation(top, range, height) - expected)) < .001F), ((((("offset " + top) + " / ") + range) + " -> ") + height))
        }

        @JvmStatic fun main(args: Array<String>) {
            check(!Config().b("HOME_HIDE_BOTTOM_BAR"), "new feature defaults off")
            check(!Config(java.util.Map.of("IMMERSIVE_STATUS_BAR", true)).b("HOME_HIDE_BOTTOM_BAR"), "old config preserves other choices and defaults off")
            check(!Config().b("HOME_GLASS_BOTTOM_BAR"), "glass defaults off")
            var previous: Config = Config(java.util.Map.of("HOME_HIDE_BOTTOM_BAR", true, "NAVIGATION_EDGE_TO_EDGE", true))
            check(((!previous.b("HOME_GLASS_BOTTOM_BAR") && previous.b("HOME_HIDE_BOTTOM_BAR")) && previous.b("NAVIGATION_EDGE_TO_EDGE")), "glass upgrade preserves existing interface choices")
            check(previous.with("HOME_GLASS_BOTTOM_BAR", true).b("HOME_HIDE_BOTTOM_BAR"), "glass independent of bottom bar hiding")
            var upgraded: Config = Config(java.util.Map.of("HOME_GLASS_BOTTOM_BAR", true, "HOME_GLASS_ACTION", "home", "HOME_FLOATING_GLASS_EFFECTS", true))
            check((upgraded.b("HOME_FLOATING_GLASS_EFFECTS") && upgraded.s("HOME_GLASS_ACTION").equals("home")), "existing floating settings retain effects and action on upgrade")
            var transparent: Config = upgraded.with("HOME_FLOATING_GLASS_EFFECTS", false)
            check((transparent.b("HOME_GLASS_BOTTOM_BAR") && !transparent.b("HOME_FLOATING_GLASS_EFFECTS")), "effects off keeps floating dock enabled")
            check(!transparent.with("HOME_GLASS_BOTTOM_BAR", false).with("HOME_GLASS_BOTTOM_BAR", true).b("HOME_FLOATING_GLASS_EFFECTS"), "parent off and on preserves effects choice")
            check((HomeBarSync.floatingWindowY(0F, 46, 308) == 46), "expanded child window keeps baseline")
            check((HomeBarSync.floatingWindowY(.5F, 46, 308) == -131), "half collapse moves entire surface continuously")
            check((HomeBarSync.floatingWindowY(1F, 46, 308) == -308), "collapsed surface top reaches physical screen bottom")
            check((HomeBarSync.floatingWindowY(1F, -44, 308) == -308), "small inset also hides entire window below screen")
            check(((HomeBarSync.floatingWindowY(-1F, 46, 308) == 46) && (HomeBarSync.floatingWindowY(2F, 46, 308) == -308)), "window movement clamps overscroll")
            offset(0, 132, 200, 0F)
            offset(-33, 132, 200, 50F)
            offset(-66, 132, 200, 100F)
            offset(-132, 132, 200, 200F)
            offset(-300, 132, 200, 200F)
            offset(60, 132, 200, 0F)
            offset(Integer.MIN_VALUE, 132, 200, 200F)
            offset(-66, 132, 100, 50F)
            offset(-44, 88, 160, 80F)
            offset(-66, 0, 200, 0F)
            offset(-66, -1, 200, 0F)
            offset(-66, 132, 0, 0F)
            offset(-66, 132, -1, 0F)
            check((HomeBarSync.opacity(HomeBarSync.fraction(0, 132)) == 1F), "expanded bar keeps original opacity")
            check((Math.abs((HomeBarSync.opacity(HomeBarSync.fraction(-33, 132)) - .75F)) < .001F), "quarter collapse fades continuously")
            check((Math.abs((HomeBarSync.opacity(HomeBarSync.fraction(-66, 132)) - .5F)) < .001F), "half collapse is half opaque")
            check((HomeBarSync.opacity(HomeBarSync.fraction(-132, 132)) == 0F), "collapsed bar fully fades out")
            check((HomeBarSync.opacity(HomeBarSync.fraction(-300, 132)) == 0F), "over-scroll remains invisible")
            check((HomeBarSync.opacity(HomeBarSync.fraction(60, 132)) == 1F), "positive offset stays visible")
            check((HomeBarSync.opacity(HomeBarSync.fraction(Integer.MIN_VALUE, 132)) == 0F), "extreme negative offset safely clamps")
            check((HomeBarSync.opacity(HomeBarSync.fraction(-66, 0)) == 1F), "missing scroll range keeps bar visible")
            check(((HomeBarSync.opacity(-.2F) == 1F) && (HomeBarSync.opacity(1.2F) == 0F)), "opacity clamps measured progress")
            System.out.println(("Home bar tests passed: " + checks))
        }
    }
}
