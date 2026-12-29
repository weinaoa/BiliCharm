// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.webkit.WebView

/** Some pages (notably author space) scroll a panel while WebView.scrollY stays zero. */
internal class BackToTopWeb(
    private val view: WebView, x: Float, y: Float,
    private val active: () -> Boolean, private val moved: (BackToTopScroll, Float) -> Unit
) : Runnable {
    private var previous: Int? = null
    private var closed = false
    private val location = IntArray(2).also(view::getLocationOnScreen)
    private val nx = ((x - location[0]) / view.width).coerceIn(0f, 1f)
    private val ny = ((y - location[1]) / view.height).coerceIn(0f, 1f)
    private var offsets: List<Int> = emptyList()
    private val target = BackToTopScroll(view, this, atStart = { previous == 0 }, currentDepth = { previous ?: 0 }, webReturn = {
        view.evaluateJavascript(script("panels.forEach(p => p.scrollTo({top:0,behavior:'smooth'}))"), null)
    }, save = ::bookmark)

    private fun bookmark(): (() -> Boolean)? {
        val url = view.url ?: return null
        val saved = offsets.takeIf { list -> list.any { it > 0 } } ?: return null
        // Only interpolate validated numeric offsets, never page-provided script or text.
        val restore = script("""
            const saved = [${saved.joinToString(",")}];
            if (panels.length === saved.length)
                panels.forEach((p,i) => p.scrollTo({top:saved[i],behavior:'instant'}));
        """)
        return {
            val same = view.url == url
            if (same) view.evaluateJavascript(restore, null)
            same
        }
    }

    // Only inspect the touched element's scrollable ancestors. No DOM mutations or JS bridge.
    private fun script(action: String) = """
        (() => {
            let el = document.elementFromPoint(innerWidth * $nx, innerHeight * $ny);
            const panels = [];
            for (; el && el !== document.scrollingElement; el = el.parentElement) {
                if (el.scrollHeight > el.clientHeight && /^(auto|scroll|overlay)$/.test(getComputedStyle(el).overflowY))
                    panels.push(el);
            }
            $action
        })()
    """.trimIndent()

    private val measure = script("""
        const offsets = panels.map(p => Math.round(p.scrollTop));
        return [Math.round(offsets.reduce((sum,y) => sum + y, 0) * devicePixelRatio), ...offsets];
    """)

    override fun run() {
        if (closed || !view.isAttachedToWindow || !view.isShown || !active()) return
        try {
            view.evaluateJavascript(measure) { result ->
                if (closed || !active()) return@evaluateJavascript
                val values = result?.removeSurrounding("[", "]")?.split(',')?.map {
                    it.trim().toIntOrNull() ?: return@evaluateJavascript
                } ?: return@evaluateJavascript
                val next = values.first()
                offsets = values.drop(1)
                val last = previous
                previous = next
                if (last != null && next != last && view.scrollY == 0) moved(target, (next - last).toFloat())
                view.postDelayed(this, 64)
            }
        } catch (error: RuntimeException) {
            HookRuntime.log("BACK_TO_TOP_WEB_UNAVAILABLE: ${error.javaClass.simpleName}")
        }
    }

    fun close() {
        closed = true
        view.removeCallbacks(this)
    }
}
