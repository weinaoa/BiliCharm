/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.withScale

/** A settings destination, with a stable handle for the optional value binding. */
internal class SettingsNavigationRow(
    private val widgets: SettingsWidgets,
    category: SettingsPages.Category,
    open: () -> Unit
) {
    val summary = widgets.label(category.summary, 13, widgets.muted)
    val view = widgets.row().apply {
        isFocusable = true
        setOnClickListener { open() }
        addView(SettingsGlyph(context, category.icon, widgets.accent), LinearLayout.LayoutParams(widgets.dp(28), widgets.dp(28)))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(widgets.dp(14), 0, widgets.dp(12), 0)
            addView(widgets.label(category.title, 16).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(summary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(5) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(SettingsGlyph(context, "next", widgets.muted), LinearLayout.LayoutParams(widgets.dp(18), widgets.dp(18)))
    }
}

// Each glyph is created in code with an explicit symbol and palette color.
@android.annotation.SuppressLint("ViewConstructor")
internal class SettingsGlyph(context: Context, private val symbol: String, color: Int) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 1.65f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private fun trace(canvas: Canvas, vararg points: Float) {
        path.rewind()
        path.moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) path.lineTo(points[i], points[i + 1])
        canvas.drawPath(path, stroke)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.withScale(width / 24f, height / 24f) {
            when (symbol) {
                "appearance" -> {
                    canvas.drawRoundRect(5f, 3f, 19f, 21f, 3f, 3f, stroke)
                    canvas.drawLine(9f, 7f, 15f, 7f, stroke)
                    canvas.drawLine(9f, 17f, 15f, 17f, stroke)
                }
                "home" -> {
                    canvas.drawRoundRect(3f, 8f, 21f, 17f, 4f, 4f, stroke)
                    for (x in listOf(7f, 12f, 17f)) canvas.drawCircle(x, 12.5f, .7f, stroke)
                }
                "playback" -> trace(canvas, 8f, 4f, 20f, 12f, 8f, 20f, 8f, 4f)
                "live" -> {
                    canvas.drawLine(12f, 13f, 12f, 21f, stroke)
                    canvas.drawCircle(12f, 10f, 2f, stroke)
                    canvas.drawArc(6f, 4f, 18f, 16f, 140f, 80f, false, stroke)
                    canvas.drawArc(6f, 4f, 18f, 16f, -40f, 80f, false, stroke)
                    canvas.drawArc(2f, 0f, 22f, 20f, 140f, 80f, false, stroke)
                    canvas.drawArc(2f, 0f, 22f, 20f, -40f, 80f, false, stroke)
                }
                "comment" -> {
                    trace(canvas, 4f, 5f, 20f, 5f, 20f, 16f, 11f, 16f, 6f, 20f, 6f, 16f, 4f, 16f, 4f, 5f)
                    canvas.drawLine(8f, 10f, 16f, 10f, stroke)
                }
                "mine" -> {
                    canvas.drawCircle(12f, 7.5f, 3.5f, stroke)
                    canvas.drawArc(5f, 13f, 19f, 25f, 180f, 180f, false, stroke)
                }
                "backup" -> {
                    trace(canvas, 4f, 12f, 4f, 20f, 20f, 20f, 20f, 12f)
                    trace(canvas, 8f, 11f, 12f, 15f, 16f, 11f)
                    canvas.drawLine(12f, 4f, 12f, 15f, stroke)
                }
                "about" -> {
                    canvas.drawCircle(12f, 12f, 8f, stroke)
                    canvas.drawPoint(12f, 8f, stroke)
                    canvas.drawLine(12f, 11f, 12f, 16f, stroke)
                }
                "diagnostics" -> trace(canvas, 3f, 12f, 7f, 12f, 10f, 5f, 14f, 19f, 17f, 12f, 21f, 12f)
                "language" -> {
                    canvas.drawCircle(12f, 12f, 8f, stroke)
                    canvas.drawOval(8f, 4f, 16f, 20f, stroke)
                    canvas.drawLine(4f, 12f, 20f, 12f, stroke)
                }
                "update" -> {
                    canvas.drawArc(4f, 4f, 20f, 20f, 0f, 310f, false, stroke)
                    trace(canvas, 15f, 6f, 19f, 6f, 19f, 2f)
                }
                "next" -> {
                    if (layoutDirection == LAYOUT_DIRECTION_RTL) {
                        canvas.translate(24f, 0f)
                        canvas.scale(-1f, 1f)
                    }
                    trace(canvas, 9f, 5f, 16f, 12f, 9f, 19f)
                }
                else -> {
                    canvas.drawRoundRect(3f, 4f, 21f, 20f, 2f, 2f, stroke)
                    canvas.drawLine(7f, 9f, 15f, 9f, stroke)
                    canvas.drawLine(11f, 14f, 18f, 14f, stroke)
                }
            }
        }
    }
}
