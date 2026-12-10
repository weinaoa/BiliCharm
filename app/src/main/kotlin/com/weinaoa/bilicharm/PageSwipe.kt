package com.weinaoa.bilicharm



/**

 * Conservative page swipe: lock direction early, commit only on release.

 */
class PageSwipe {
    private var x: Float = 0F
    private var y: Float = 0F
    private var slop: Float = 0F
    private var threshold: Float = 0F

    private var time: Long = 0L

    private var candidate: Boolean = false
    private var owned: Boolean = false

    fun down(x: Float, y: Float, density: Float, width: Float, touchSlop: Float, time: Long, allowed: Boolean) {
        this.x = x
        this.y = y
        this.time = time
        slop = maxOf((12 * density), touchSlop)
        threshold = maxOf((96 * density), (width * .25F))
        candidate = allowed
        owned = false
    }

    fun move(x: Float, y: Float, time: Long): Boolean {
        if (!candidate) {
            return owned
        }
        var dx: Float = Math.abs((x - this.x))
        var dy: Float = Math.abs((y - this.y))
        if (!owned) {
            if (((time - this.time) > 500)) {
                candidate = false
                return false
            }
            if ((maxOf(dx, dy) < slop)) {
                return false
            }
            if ((dx < (2 * dy))) {
                candidate = false
                return false
            }
            owned = true
        }
        return true
    }

    fun release(x: Float, y: Float): Int {
        var dx: Float = (x - this.x)
        var dy: Float = Math.abs((y - this.y))
        var step: Int = (if ((((candidate && owned) && (Math.abs(dx) >= threshold)) && (Math.abs(dx) >= (2 * dy)))) ((if ((dx < 0)) 1 else -1)) else 0)
        reset()
        return step
    }

    fun owned(): Boolean {
        return owned
    }

    fun cancel() {
        candidate = false
    }

    fun reset() {
        candidate = false
        owned = false
    }
}
