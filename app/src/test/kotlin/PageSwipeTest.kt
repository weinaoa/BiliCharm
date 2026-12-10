import com.weinaoa.bilicharm.PageSwipe

class PageSwipeTest {
    companion object {
        @JvmField var checks: Int = 0

        @JvmStatic fun check(value: Boolean, name: String) {
            checks++
            if (!value) {
                throw AssertionError(name)
            }
        }

        @JvmStatic fun start(): PageSwipe {
            var s: PageSwipe = PageSwipe()
            s.down(200F, 200F, 1F, 360F, 8F, 0, true)
            return s
        }

        @JvmStatic fun main(args: Array<String>) {
            var s = start()
            check((!s.move(202F, 201F, 20) && (s.release(202F, 201F) == 0)), "tap passes through")
            s = start()
            check((s.move(120F, 201F, 100) && (s.release(120F, 201F) == 0)), "short horizontal cancels click without page switch")
            s = start()
            s.move(100F, 210F, 100)
            check((s.release(100F, 210F) == 1), "left goes next")
            s = start()
            s.move(300F, 210F, 100)
            check((s.release(300F, 210F) == -1), "right goes previous")
            s = start()
            check(!s.move(205F, 240F, 50), "vertical scroll native")
            check((!s.move(50F, 240F, 150) && (s.release(50F, 240F) == 0)), "vertical cannot become page swipe")
            s = start()
            check((!s.move(220F, 220F, 50) && (s.release(50F, 220F) == 0)), "diagonal rejected")
            s = start()
            check((!s.move(50F, 200F, 600) && (s.release(50F, 200F) == 0)), "long press rejected")
            s = start()
            s.move(170F, 200F, 50)
            s.cancel()
            check((s.owned() && (s.release(50F, 200F) == 0)), "multitouch cancels claimed swipe")
            s = start()
            s.cancel()
            check((!s.move(50F, 200F, 100) && (s.release(50F, 200F) == 0)), "multitouch before claim")
            s = start()
            s.move(50F, 200F, 100)
            check((s.release(180F, 200F) == 0), "return below threshold")
            s = start()
            s.move(50F, 200F, 100)
            check((s.release(50F, 290F) == 0), "release direction must remain horizontal")
            s = PageSwipe()
            s.down(400F, 200F, 2F, 720F, 16F, 0, true)
            s.move(220F, 200F, 100)
            check((s.release(220F, 200F) == 0), "density scaled threshold")
            s = PageSwipe()
            s.down(400F, 200F, 1F, 1000F, 8F, 0, true)
            s.move(200F, 200F, 100)
            check((s.release(200F, 200F) == 0), "wide screen threshold")
            s = PageSwipe()
            s.down(200F, 200F, 1F, 360F, 8F, 0, false)
            check((!s.move(50F, 200F, 100) && (s.release(50F, 200F) == 0)), "excluded controls")
            s = start()
            s.move(50F, 200F, 100)
            s.reset()
            check((!s.owned() && (s.release(50F, 200F) == 0)), "cancel resets")
            System.out.println((("PageSwipeTest PASS: " + checks) + " checks"))
        }
    }
}
