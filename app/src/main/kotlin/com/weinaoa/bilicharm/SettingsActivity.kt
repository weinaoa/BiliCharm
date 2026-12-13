/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.net.toUri

/** The standalone module launcher and setup instructions. */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val language = SettingsStore.load(this).s("APP_LANGUAGE")
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val widgets = SettingsWidgets(this, dark, language)
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val side = widgets.dp(maxOf(24, (resources.configuration.screenWidthDp - 540) / 2))
            setPadding(side, widgets.dp(32), side, widgets.dp(24))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(widgets.background)
            addView(content, -1, -2)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, windowInsets ->
            val safe = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            windowInsets
        }

        content.addView(widgets.label("BiliCharm", 34).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            ViewCompat.setAccessibilityHeading(this, true)
        })
        content.addView(widgets.label("为哔哩哔哩 Android 客户端提供界面美化与功能增强。", 16, widgets.muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(10) })

        val instructions = widgets.card().apply {
            setPadding(widgets.dp(18), widgets.dp(18), widgets.dp(18), widgets.dp(18))
            addView(widgets.label("如何进入模块设置", 18).apply {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                ViewCompat.setAccessibilityHeading(this, true)
            })
            addView(widgets.label("在 LSPosed 或 NPatch 本地模式中启用 BiliCharm，勾选哔哩哔哩并重启客户端。", 15, widgets.muted),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(10) })
            addView(widgets.label("哔哩哔哩 → 我的 → 设置 → BiliCharm", 15),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(10) })
        }
        content.addView(instructions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(26) })

        val open = Button(this).apply {
            text = SettingsText.text("打开模块设置", language)
            isAllCaps = false
            textSize = 16f
            setTextColor(if (dark) 0xff321928.toInt() else Color.WHITE)
            stateListAnimator = null
            minimumHeight = widgets.dp(54)
            setPadding(widgets.dp(16), widgets.dp(12), widgets.dp(16), widgets.dp(12))
            background = RippleDrawable(widgets.ripple, GradientDrawable().apply {
                setColor(widgets.accent)
                cornerRadius = widgets.dp(10).toFloat()
            }, null)
            setOnClickListener {
                val request = SettingsRoute.launch(this@SettingsActivity)
                if (request != null) startActivity(request)
                else toast("未安装官方哔哩哔哩", language)
            }
        }
        content.addView(open, LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(16) })
        content.addView(widgets.divider(), LinearLayout.LayoutParams(-1, widgets.dp(1)).apply {
            topMargin = widgets.dp(28)
            bottomMargin = widgets.dp(16)
        })

        content.addView(widgets.label("版本 %s", 14, widgets.muted).apply {
            text = text.toString().replace("%s", BuildConfig.VERSION_NAME)
        })
        content.addView(widgets.label("GitHub 仓库", 14, widgets.muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = widgets.dp(16) })
        content.addView(widgets.label(ModuleUpdatePolicy.REPOSITORY, 15, widgets.accent).apply {
            minHeight = widgets.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, ModuleUpdatePolicy.REPOSITORY.toUri()))
                } catch (_: ActivityNotFoundException) {
                    toast("未找到可打开仓库链接的应用", language)
                }
            }
        })

        setContentView(scroll)
        ViewCompat.requestApplyInsets(scroll)
    }

    private fun toast(message: String, language: String) {
        Toast.makeText(this, SettingsText.text(message, language), Toast.LENGTH_LONG).show()
    }
}
