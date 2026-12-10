/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.TypedValue
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.PixelCopy
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.drawable.toDrawable

/** Paint native surface color through navigation padding, including Compose-painted backgrounds. */
internal class NavigationInsetSurface(private val target: ViewGroup, private val source: ViewGroup = target,
                                      webWindow: Window? = null) {
    private val footer = Color.TRANSPARENT.toDrawable()
    private val touchInset = NavigationTouchSafety.Reservation()
    private var lastSample: android.util.Size? = null
    private var layoutObserver: ViewTreeObserver? = null
    private val webBackdrop = webWindow?.let { WebBackdrop(it, source) { color -> footer.color = color } }
    private val layoutChanges = ViewTreeObserver.OnGlobalLayoutListener {
        // Keyboard/emoji content can change while the Dialog's outer bounds stay fixed.
        lastSample = null
    }

    fun apply(inset: Int) {
        val height = target.height
        val band = inset.coerceIn(0, height)
        footer.setBounds(0, height - band, target.width, height)
        if (layoutObserver == null) attachOverlay()
        touchInset.place(target, inset)
        val backdrop = webBackdrop
        if (backdrop == null) {
            sampleSurface()
        } else {
            if (surfaceColor() == null) fallbackColor(useSource = true)?.let { footer.color = it }
            backdrop.refresh()
        }
    }

    private fun attachOverlay() {
        target.overlay.add(footer)
        layoutObserver = source.viewTreeObserver.also { it.addOnGlobalLayoutListener(layoutChanges) }
    }

    fun surfaceColor(): Int? = footer.color.takeIf { Color.alpha(it) == 255 }

    private fun sampleSurface() {
        val width = source.width
        val height = source.height - source.paddingBottom
        if (width < 1 || height < 1 || source.isLayoutRequested) return
        if (lastSample?.let { it.width == width && it.height == height } == true) return

        // Read a pixel from the outer margin, above the navigation padding. Recording only
        // this patch avoids allocating a half-window bitmap for a single color.
        val column = minOf(8, (width / 2 - 1).coerceAtLeast(0))
        val row = ((height - 4) / 2).coerceIn(0, (source.height / 2 - 1).coerceAtLeast(0))
        val color = try {
            readPixel(column, row)
        } catch (_: ReflectiveOperationException) {
            null
        } catch (_: RuntimeException) {
            null
        }
        if (color == null || Color.alpha(color) == 255) {
            lastSample = android.util.Size(width, height)
            if (color != null) footer.color = color
        }
        if (surfaceColor() == null) fallbackColor(useSource = false)?.let { footer.color = it }
    }

    private fun readPixel(column: Int, row: Int): Int? {
        fun drawSample(canvas: Canvas) {
            canvas.translate(-column.toFloat(), -row.toFloat())
            canvas.scale(0.5f, 0.5f)
            source.draw(canvas)
        }

        if (Build.VERSION.SDK_INT >= 29) return readHardwarePixel(::drawSample)
        val pixel = createBitmap(1, 1)
        try {
            drawSample(Canvas(pixel))
            return pixel[0, 0]
        } finally {
            pixel.recycle()
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun readHardwarePixel(drawSample: (Canvas) -> Unit): Int? {
        val patch = RenderNode("Navigation surface sample")
        patch.setPosition(0, 0, 1, 1)
        try {
            val canvas = patch.beginRecording()
            try {
                drawSample(canvas)
            } finally {
                patch.endRecording()
            }
            val frame = Reflector.callStaticMethod(HardwareRenderer::class.java,
                "createHardwareBitmap", patch, 1, 1) as? Bitmap ?: return null
            try {
                val readable = frame.copy(Bitmap.Config.ARGB_8888, false) ?: return null
                try {
                    return readable[0, 0]
                } finally {
                    readable.recycle()
                }
            } finally {
                frame.recycle()
            }
        } finally {
            patch.discardDisplayList()
        }
    }

    private fun fallbackColor(useSource: Boolean): Int? {
        val background = (source.background as? ColorDrawable)?.color
        if (useSource && background != null && Color.alpha(background) == 255) return background
        val attribute = TypedValue()
        if (!source.context.theme.resolveAttribute(android.R.attr.colorBackground, attribute, true)) return null
        return attribute.data.takeIf { attribute.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT }
    }

    /** Read the composited WebView without drawing its hardware view hierarchy offscreen. */
    private class WebBackdrop(private val window: Window, private val source: ViewGroup, private val onColor: (Int) -> Unit) {
        private val main = Handler(Looper.getMainLooper())
        private var nextCapture = 0L
        private var pending = false
        private var ticket = 0L

        fun refresh() {
            val now = SystemClock.uptimeMillis()
            if (pending || now < nextCapture || source.isLayoutRequested) return
            val band = sampleBand() ?: return
            val strip = createBitmap(band.width(), 1)
            val request = ++ticket
            pending = true
            nextCapture = now + SAMPLE_SPACING_MS
            try {
                PixelCopy.request(window, band, strip, { result ->
                    try {
                        if (request == ticket && result == PixelCopy.SUCCESS && sampleBand() == band) {
                            mostFrequentColor(strip)?.let(onColor)
                        }
                    } finally {
                        strip.recycle()
                        pending = false
                    }
                }, main)
            } catch (_: IllegalArgumentException) {
                strip.recycle()
                pending = false
            }
        }

        fun invalidate() {
            ticket++
            nextCapture = 0L
        }

        private fun sampleBand(): Rect? {
            val decor = window.decorView
            if (!source.isAttachedToWindow || !source.isShown || !source.hasWindowFocus() ||
                source.rootView !== decor) return null
            val pos = IntArray(2).also(source::getLocationInWindow)
            val left = pos[0] + source.paddingLeft + toPixels(4f)
            val right = minOf(left + 9, pos[0] + source.width - source.paddingRight)
            val row = pos[1] + source.height - source.paddingBottom - toPixels(2f)
            if (row < pos[1] + source.paddingTop) return null
            val bounds = Rect(left, row, right, row + 1)
            return bounds.takeIf { !it.isEmpty && it.intersect(0, 0, decor.width, decor.height) }
        }

        private fun mostFrequentColor(strip: Bitmap): Int? {
            val counts = mutableMapOf<Int, Int>()
            for (column in 0 until strip.width) {
                val pixel = strip[column, 0]
                if (Color.alpha(pixel) == 255) counts[pixel] = counts.getOrDefault(pixel, 0) + 1
            }
            return counts.maxByOrNull { it.value }?.key
        }

        private fun toPixels(dp: Float): Int =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, source.resources.displayMetrics).toInt().coerceAtLeast(1)

        private companion object { const val SAMPLE_SPACING_MS = 500L }
    }

    fun restore() {
        webBackdrop?.invalidate()
        touchInset.release()
        layoutObserver?.let { registered ->
            target.overlay.remove(footer)
            val tree = if (registered.isAlive) registered else source.viewTreeObserver
            if (tree.isAlive) tree.removeOnGlobalLayoutListener(layoutChanges)
        }
        layoutObserver = null
        lastSample = null
    }
}
