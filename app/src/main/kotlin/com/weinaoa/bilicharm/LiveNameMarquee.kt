// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.text.style.ReplacementSpan
import android.view.Choreographer
import android.view.animation.AnimationUtils

/** Keep Lynx's original hit targets. Only a drawn nickname requests another frame. */
internal class LiveNameMarquee(
    private val name: String, private val width: Int, measured: Float, em: Float,
    private val redraw: (LiveNameMarquee) -> Unit
) : ReplacementSpan(), Choreographer.FrameCallback {
    private val loop = LiveNameFit.Loop(measured, em)
    private val mask = Paint().apply {
        val fade = minOf(.15f, .45f * em / width)
        shader = LinearGradient(0f, 0f, width.toFloat(), 0f,
            intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
            floatArrayOf(0f, fade, 1f - fade, 1f), Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val frames = Choreographer.getInstance()
    private var startTime = -1L
    private var pending = false
    private var stopped = false

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return width
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                      top: Int, y: Int, bottom: Int, paint: Paint) {
        if (stopped) return
        val now = AnimationUtils.currentAnimationTimeMillis()
        if (startTime < 0) startTime = now
        val offset = loop.offset(now - startTime)
        val right = width.toFloat()
        val saved = canvas.save()
        try {
            canvas.translate(x, 0f)
            if (!canvas.clipRect(0f, top.toFloat(), right, bottom.toFloat())) return
            // Isolate the alpha mask from the avatar, background and second line.
            canvas.saveLayer(0f, top.toFloat(), right, bottom.toFloat(), null)
            canvas.drawText(name, -offset, y.toFloat(), paint)
            val next = loop.period - offset
            if (next < right) canvas.drawText(name, next, y.toFloat(), paint)
            canvas.drawRect(0f, top.toFloat(), right, bottom.toFloat(), mask)
        } finally {
            canvas.restoreToCount(saved)
        }
        if (!pending) {
            pending = true
            frames.postFrameCallback(this)
        }
        if (offset > 0f) FeatureProbe.ANCHOR_MARQUEE.applied()
    }

    override fun doFrame(frameTimeNanos: Long) {
        pending = false
        if (!stopped) redraw(this)
    }

    fun stop() {
        stopped = true
        if (pending) frames.removeFrameCallback(this)
    }
}
