// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.Toast
import androidx.core.graphics.drawable.toDrawable

/** Reuses the host settings scroll container, toolbar, theme and insets. */
internal class FeatureDiagnosticsPage(private val ui: SettingsWidgets, private val body: LinearLayout) {
    private val context = ui.context
    private val expanded = mutableSetOf<FeatureProbe>()
    private var filter = Filter.ALL
    private enum class Filter(val title: String) { ALL("全部"), ENABLED("已启用"), ISSUES("需关注") }

    private fun snapshot(): FeatureReport {
        val host = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        val config = BiliCharmModule.runningConfig
        val version = "BiliCharm ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · B站 $host · API ${Build.VERSION.SDK_INT}"
        return FeatureReport(version, FeatureProbe.entries.map { it.snapshot(config, Build.VERSION.SDK_INT) })
    }

    fun render(): Unit = draw(snapshot())

    private fun draw(report: FeatureReport): Unit = with(ui) {
        body.removeAllViews()
        val overview = card()
        body.addView(overview)
        overview.addView(row().apply {
            orientation = LinearLayout.VERTICAL
            addView(label(report.summary, 16, ink))
            addView(label(report.version, 12, muted).apply { setPadding(0, dp(6), 0, 0) })
        })
        addCardRow(overview, LinearLayout(context).apply {
            addView(action("刷新") { render() }, LayoutParams(0, -2, 1f))
            addView(action("复制报告") { copy(report) }, LayoutParams(0, -2, 1f))
        })
        body.addView(label("仅统计本次进程，按运行中的配置显示。回调不代表执行成功。点按功能查看详情。", 13, muted).apply {
            setPadding(dp(4), dp(12), dp(4), dp(10))
        })
        body.addView(LinearLayout(context).apply {
            Filter.entries.forEach { option ->
                val button = action(option.title) {
                    filter = option
                    draw(report)
                }
                button.isSelected = filter == option
                if (button.isSelected) button.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor((accent and 0xffffff) or 0x19000000)
                } else button.setTextColor(muted)
                addView(button, LayoutParams(0, -2, 1f))
            }
        })
        val rows = report.results.filter {
            when (filter) {
                Filter.ALL -> true
                Filter.ENABLED -> it.state != CheckState.OFF
                Filter.ISSUES -> it.state.attention
            }
        }
        if (rows.isEmpty()) body.addView(label(if (filter == Filter.ISSUES) "暂无需关注的记录" else "暂无已启用的功能", 15, muted)
            .apply { setPadding(dp(12), dp(24), dp(12), dp(24)) })
        rows.groupBy { SettingsPages.title(it.feature.group) }.forEach { (group, results) ->
            body.addView(label(group, 14, accent).apply { setPadding(dp(4), dp(20), dp(4), dp(10)) })
            val section = card()
            body.addView(section)
            for (item in results) addCardRow(section, resultRow(item))
        }
    }

    private fun resultRow(item: FeatureResult) = with(ui) {
        val color = when (item.state) {
            CheckState.APPLIED, CheckState.VERIFIED -> if (dark) 0xff80dbad else 0xff16714a
            CheckState.READY, CheckState.CALLED -> if (dark) 0xff9dcaff else 0xff265f9e
            CheckState.PARTIAL -> if (dark) 0xffffce88 else 0xff8a5307
            CheckState.OFF, CheckState.LOADING -> muted.toLong()
            else -> if (dark) 0xffffa6a0 else 0xffae3029
        }.toInt()
        val line = LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(label(item.feature.title, 15), LayoutParams(0, -2, 1f))
            addView(label(item.state.title, 14, color).apply { setPaddingRelative(dp(10), 0, 0, 0) })
        }
        row().apply {
            orientation = LinearLayout.VERTICAL
            addView(line, LayoutParams(-1, -2))
            if (item.detail.isNotEmpty()) {
                val details = label(item.detail, 13, muted).apply {
                    setPadding(0, dp(8), 0, 0)
                    visibility = if (item.feature in expanded) View.VISIBLE else View.GONE
                }
                addView(details)
                background = RippleDrawable(ripple, null, Color.WHITE.toDrawable())
                setOnClickListener {
                    val show = expanded.add(item.feature)
                    if (!show) expanded.remove(item.feature)
                    details.visibility = if (show) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun copy(report: FeatureReport) {
        val message = runCatching {
            val clipboard = requireNotNull(context.getSystemService(ClipboardManager::class.java))
            clipboard.setPrimaryClip(ClipData.newPlainText("BiliCharm", report.copyText()))
            "检测报告已复制"
        }.getOrElse { "复制失败" }
        Toast.makeText(context, SettingsText.text(message, ui.language), Toast.LENGTH_SHORT).show()
    }
}
