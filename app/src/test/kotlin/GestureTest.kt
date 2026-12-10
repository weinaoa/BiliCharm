import com.weinaoa.bilicharm.*

/** Observable gesture scenarios from the pinned PiliPlus centre branch. */
object GestureTest {
    @JvmStatic fun main(args: Array<String>) {
        var checks = 0
        fun check(value: Boolean, name: String) { checks++; kotlin.check(value) { name } }
        fun start(full: Boolean = false, reverse: Boolean = false, density: Float = 1F,
                  x: Float = 150F): FullscreenSwipe = FullscreenSwipe().apply {
            down(x * density, 150F * density, 300F * density, 300F * density,
                density, full, reverse, true, panSlopDp = 0f)
        }
        for (full in listOf(false, true)) for (reverse in listOf(false, true)) {
            val swipe = start(full, reverse)
            val y = if (full xor reverse) 154F else 146F
            val first = swipe.move(150F, y, 1, true, full)
            check(first.consume && first.cancelNative && first.target == -1, "classify before triggering")
            val trigger = swipe.move(150F, y, 1, true, full)
            check(trigger.target == if (full) 0 else 1, "trigger during move $full $reverse")
            check(!trigger.cancelNative, "cancel native once")
            check(swipe.move(150F, 210F, 1, true, !full).target == -1, "single action despite rotation/reversal")
            check(swipe.end().consume && !swipe.end().consume, "end only resets ownership")
        }
        for ((x, expected) in listOf(24.9f to "outside-player", 25f to "undecided", 275f to "undecided", 275.1f to "outside-player")) {
            val edge = FullscreenSwipe()
            edge.down(x, 150f, 300f, 300f, 1f, false, false, true)
            check(edge.diagnostic() == expected, "25dp edge at $x")
        }
        val pan = FullscreenSwipe()
        pan.down(150f, 150f, 300f, 300f, 1f, true, false, true, 16f)
        check(!pan.move(150f, 166f, 1, true, true).consume, "wait for pan slop")
        check(!pan.move(150f, 169f, 1, true, true).consume, "anchor at accepted focal point")
        check(pan.move(150f, 170f, 1, true, true).cancelNative, "classify from accepted point")
        check(pan.move(150f, 171.5f, 1, true, true).target == -1, "strict post-pan threshold")
        check(pan.move(150f, 172f, 1, true, true).target == 0, "exit after post-pan threshold")
        var swipe = start()
        check(!swipe.move(150.5F, 150.5F, 1, true, false).consume, "distance squared below one")
        check(swipe.move(150F, 148F, 1, true, false).cancelNative, "vertical classification")
        check(swipe.move(150F, 147.5F, 1, true, false).target == -1, "strict 2.5 threshold")
        check(swipe.move(150F, 147.4F, 1, true, false).target == 1, "over 2.5 triggers without release")
        swipe = start(density = 3F)
        swipe.move(450F, 444F, 1, true, false)
        check(swipe.move(450F, 442.5F, 1, true, false).target == -1, "density normalized boundary")
        check(swipe.move(450F, 442F, 1, true, false).target == 1, "density normalized trigger")
        swipe = start()
        check(!swipe.move(160F, 130F, 1, true, false).consume, "diagonal waits for 3 to 1")
        check(swipe.move(160F, 119F, 1, true, false).cancelNative, "becomes vertical later")
        swipe = start()
        check(!swipe.move(181F, 140F, 1, true, false).consume, "horizontal native")
        check(swipe.move(150F, 80F, 1, true, false).target == -1, "horizontal direction latched")
        swipe = start()
        swipe.move(150F, 155F, 1, true, false)
        check(swipe.move(150F, 155F, 1, true, false).target == -1, "wrong direction no transition")
        check(swipe.move(150F, 80F, 1, true, false).target == -1, "wrong direction still latched")
        for (x in listOf(99F, 200F, 280F)) {
            swipe = start(x = x)
            check(!swipe.move(x, 140F, 1, true, false).consume, "side section $x")
        }
        swipe = start(x = 99F)
        check(swipe.move(100F, 140F, 1, true, false).cancelNative, "section taken at classification")
        swipe = start()
        check(!swipe.move(150F, 140F, 2, true, false).consume, "two pointers native")
        swipe = start()
        swipe.move(150F, 148F, 1, true, false)
        check(swipe.cancelPointers().consume, "cancel owned stream")
        check(swipe.move(150F, 80F, 1, true, false).target == -1, "cancel cannot trigger")
        swipe = start()
        check(!swipe.move(150F, 140F, 1, false, false).consume, "disabled or locked")
        swipe = start()
        swipe.move(150F, 148F, 1, true, false)
        check(swipe.move(150F, 140F, 1, true, true).target == -1, "external state change cancels")
        check(!Config().b("FULLSCREEN_GESTURE"), "opt in default")
        println("GestureTest PASS: $checks checks")
    }
}
