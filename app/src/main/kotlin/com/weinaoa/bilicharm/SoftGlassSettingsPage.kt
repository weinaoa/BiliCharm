/* SPDX-License-Identifier: GPL-3.0-or-later
 * Native settings editor; rendering and parameter normalization use the pinned material pipeline.
 */
package com.weinaoa.bilicharm

import android.app.AlertDialog
import android.content.*
import android.view.*
import android.widget.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.weinaoa.bilicharm.hypermodifier.model.AdvancedMaterialFineTuning
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import java.util.Locale
import kotlin.math.roundToInt

internal const val SOFT_GLASS_SETTINGS_PAGE = "柔光玻璃参数"

/** Content for the shared settings container; edits join its normal cross-page draft. */
@androidx.annotation.RequiresApi(33)
internal class SoftGlassSettingsPage(private val context: Context, initial: SoftGlassParameters,
    private val dark: Boolean, private val language: String, private val change: (SoftGlassParameters) -> Unit) {
    private val ui = SettingsWidgets(context, dark, language)
    private val owner = InjectedViewTreeOwner()
    private var preview by mutableStateOf(initial.normalized())
    private var current: SoftGlassParameters
        get() = preview
        set(value) { preview = value.normalized(); change(preview) }
    private var released = false
    private lateinit var compose: ComposeView
    private lateinit var body: LinearLayout
    lateinit var scroll: ScrollView
        private set
    private var group: LinearLayout? = null
    private var selected = 0
    private val tabViews = mutableListOf<TextView>()
    val view: View

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ui.background)
        }
        compose = ComposeView(injectedComposeContext(context))
        compose.setViewTreeLifecycleOwner(owner)
        compose.setViewTreeViewModelStoreOwner(owner)
        compose.setViewTreeSavedStateRegistryOwner(owner)
        compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        compose.setParentCompositionContext(compose.createLifecycleAwareWindowRecomposer(lifecycle = owner.lifecycle))
        compose.setContent {
            MaterialTheme(colorScheme = MhmPresetColors.material(dark)) { GlassParameterPreview(current, dark, language) }
        }
        root.addView(ui.label("实时预览", 12, ui.muted).apply { setPadding(ui.dp(16), ui.dp(10), 0, ui.dp(8)) })
        root.addView(compose, LinearLayout.LayoutParams(-1,
            minOf(ui.dp(168), context.resources.displayMetrics.heightPixels / 4)).apply {
            marginStart = ui.dp(12); marginEnd = ui.dp(12); bottomMargin = ui.dp(8)
        })
        val tabs = LinearLayout(context)
        listOf("模糊与色彩", "折射与高光", "尺寸与位置").forEachIndexed { index, title ->
            val tab = ui.action(title) { selected = index; renderControls(); scroll.scrollTo(0, 0) }
            tabViews += tab
            tabs.addView(tab, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(tabs)
        scroll = ScrollView(context).apply { isFillViewport = true; clipToPadding = false }
        body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(16))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {}
            override fun onViewDetachedFromWindow(view: View) { dispose() }
        })
        view = root
        renderControls()
    }
    private fun showPrompt(prompt: AlertDialog) {
        CommentRuleStyle(ui.accent, ui.muted).show(prompt)
    }
    fun reset() {
        showPrompt(SettingsDialogBuilder(context, language).setTitle("恢复默认参数？")
            .setMessage("仅替换当前编辑内容，保存并重启后才会生效。")
            .setNegativeButton("取消", null).setPositiveButton("重置") { _, _ ->
                current = SoftGlassParameters.Default; renderControls()
            }.create())
    }
    private fun section(title: String) {
        body.addView(ui.label(title, 13, ui.muted).apply { setPadding(ui.dp(4), ui.dp(16), 0, ui.dp(8)) })
        group = ui.card()
        body.addView(group)
    }
    private fun textRow(title: String, summary: String, action: (() -> Unit)? = null) {
        val row = ui.row()
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.label(title).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
            addView(ui.label(summary, 12, ui.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        }
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        action?.let { row.addView(ui.label("›", 24, ui.muted)); row.setOnClickListener { it() } }
        ui.addCardRow(group!!, row)
    }
    private fun toggle(title: String, summary: String, checked: Boolean, change: (Boolean) -> Unit) {
        val row = ui.row()
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.label(title).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
            addView(ui.label(summary, 12, ui.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        }
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        val toggle = ui.switch(title, checked)
        row.addView(toggle, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(16) })
        toggle.setOnCheckedChangeListener { _, on ->
            change(on)
            val position = scroll.scrollY
            renderControls()
            scroll.post { scroll.scrollTo(0, position) }
        }
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        ui.addCardRow(group!!, row)
    }
    private fun slider(title: String, min: Float, max: Float, value: Float, unit: String = "", change: (Float) -> Unit) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(4))
        }
        val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        line.addView(ui.label(title), LinearLayout.LayoutParams(0, -2, 1f))
        fun format(number: Float) = String.format(Locale.ROOT, if (max > 10f) "%.0f%s" else "%.2f%s", number, unit)
        val amount = ui.label(format(value), 13, ui.accent)
        line.addView(amount); box.addView(line)
        val slider = SeekBar(context).apply {
            contentDescription = SettingsText.text(title, language)
            this.max = 1000
            progress = ((value - min) / (max - min) * 1000).roundToInt().coerceIn(0, 1000)
            progressTintList = android.content.res.ColorStateList.valueOf(ui.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(ui.accent)
            minimumHeight = ui.dp(48)
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val next = min + (max - min) * progress / 1000f
                amount.text = format(next); change(next)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        box.addView(slider, LinearLayout.LayoutParams(-1, ui.dp(48)))
        ui.addCardRow(group!!, box)
    }
    private fun fine(title: String, min: Float, max: Float, value: Float, unit: String = "",
        update: (AdvancedMaterialFineTuning, Float) -> AdvancedMaterialFineTuning) =
        slider(title, min, max, value, unit) {
            current = current.copy(navigation = current.navigation.copy(fineTuning = update(current.navigation.fineTuning, it).normalized()))
        }
    private fun renderControls() {
        body.removeAllViews(); group = null
        tabViews.forEachIndexed { index, view ->
            view.setTextColor(if (index == selected) ui.accent else ui.muted)
            view.setBackgroundColor(if (index == selected) ui.surface else android.graphics.Color.TRANSPARENT)
            view.isSelected = index == selected
        }
        val tuning = current.navigation.fineTuning
        when (selected) {
            0 -> {
                section("背景模糊")
                slider("模糊半径", 16f, 168f, current.navigation.blurRadius, " dp") {
                    current = current.copy(navigation = current.navigation.copy(blurRadius = it))
                }
                fine("玻璃模糊倍率", .1f, 1f, tuning.glassBlurRadiusMultiplier) { p, v -> p.copy(glassBlurRadiusMultiplier = v) }
                section("背景色彩")
                fine("饱和度", .75f, 1.25f, tuning.saturationMultiplier) { p, v -> p.copy(saturationMultiplier = v) }
                fine("亮度", -.2f, .2f, tuning.brightness) { p, v -> p.copy(brightness = v) }
                fine("对比度", .75f, 1.25f, tuning.contrast) { p, v -> p.copy(contrast = v) }
                fine("玻璃底色不透明度", .2f, 1f, tuning.navigationTintAlpha) { p, v -> p.copy(navigationTintAlpha = v) }
                fine("玻璃底色倍率", .5f, 1.5f, tuning.glassTintAlphaMultiplier) { p, v -> p.copy(glassTintAlphaMultiplier = v) }
                fine("浅色底色灰度", 0f, 1f, tuning.glassTintLightGray) { p, v -> p.copy(glassTintLightGray = v) }
                fine("深色底色灰度", 0f, 1f, tuning.glassTintDarkGray) { p, v -> p.copy(glassTintDarkGray = v) }
                section("纹理")
                fine("背景噪点", 0f, .2f, tuning.noiseCoefficient) { p, v -> p.copy(noiseCoefficient = v) }
                fine("玻璃噪点倍率", 0f, 2f, tuning.glassNoiseMultiplier) { p, v -> p.copy(glassNoiseMultiplier = v) }
            }
            1 -> {
                section("折射")
                toggle("启用折射", "调节玻璃边缘的形变与色散", tuning.refractionEnabled) {
                    current = current.copy(navigation = current.navigation.copy(fineTuning = current.navigation.fineTuning.copy(refractionEnabled = it)))
                }
                if (tuning.refractionEnabled) {
                    fine("折射高度", 0f, 32f, tuning.refractionHeightDp, " dp") { p, v -> p.copy(refractionHeightDp = v) }
                    fine("折射量", 0f, 32f, tuning.refractionAmountDp, " dp") { p, v -> p.copy(refractionAmountDp = v) }
                    fine("深度效果", 0f, .6f, tuning.refractionDepthEffect) { p, v -> p.copy(refractionDepthEffect = v) }
                    fine("色散", 0f, 4f, tuning.chromaticAberrationDp, " dp") { p, v -> p.copy(chromaticAberrationDp = v) }
                    toggle("折射后模糊", "平滑折射边缘", tuning.postRefractionBlurEnabled) {
                        current = current.copy(navigation = current.navigation.copy(fineTuning = current.navigation.fineTuning.copy(postRefractionBlurEnabled = it)))
                    }
                    if (tuning.postRefractionBlurEnabled) fine("折射后模糊半径", 0f, 2f, tuning.postRefractionBlurRadiusDp, " dp") { p, v -> p.copy(postRefractionBlurRadiusDp = v) }
                }
                section("边缘高光")
                fine("高光不透明度", 0f, 1f, tuning.edgeHighlightAlpha) { p, v -> p.copy(edgeHighlightAlpha = v) }
                fine("高光灰度", 0f, 1f, tuning.edgeHighlightGray) { p, v -> p.copy(edgeHighlightGray = v) }
                fine("深色高光倍率", .1f, 2f, tuning.darkHighlightMultiplier) { p, v -> p.copy(darkHighlightMultiplier = v) }
                section("兼容描边")
                fine("边缘宽度", 0f, 2f, tuning.fallbackEdgeWidthDp, " dp") { p, v -> p.copy(fallbackEdgeWidthDp = v) }
                fine("浅色描边不透明度", 0f, 1f, tuning.fallbackLightAlpha) { p, v -> p.copy(fallbackLightAlpha = v) }
                fine("深色描边不透明度", 0f, 1f, tuning.fallbackDarkAlpha) { p, v -> p.copy(fallbackDarkAlpha = v) }
            }
            else -> {
                section("调节范围")
                val geometry = current.geometry
                toggle("同步至所有底栏", "关闭后，主界面、动态与视频评论分别保存尺寸", geometry.syncAll) {
                    current = current.copy(geometry = current.geometry.copy(syncAll = it))
                }
                if (!geometry.syncAll) {
                    val targets = NavigationBarGeometryTargets.all.filter { it.key != "PiliPlus" }
                    textRow("调节对象", targets.firstOrNull { it.key == geometry.selectedTarget }?.label ?: "主界面") {
                        showPrompt(SettingsDialogBuilder(context, language).setTitle("调节对象")
                            .setSingleChoiceItems(targets.map { it.label }.toTypedArray(), targets.indexOfFirst { it.key == geometry.selectedTarget }.coerceAtLeast(0)) { d, i ->
                                current = current.copy(geometry = current.geometry.copy(selectedTarget = targets[i].key))
                                renderControls(); d.dismiss()
                            }.setNegativeButton("取消", null).create())
                    }
                }
                section("位置")
                slider("额外抬高", 0f, 48f, current.lift, " dp") { current = current.copy(lift = it) }
                val active = geometry.activeGeometry()
                slider("左侧边距", 0f, 160f, active.leftMarginDp, " dp") {
                    current = current.copy(geometry = current.geometry.withActiveGeometry(current.geometry.activeGeometry().copy(leftMarginDp = it)))
                }
                section("尺寸")
                toggle("自动宽度", "按入口数量与当前页面布局决定宽度", active.maximumWidthDp == 0f) {
                    current = current.copy(geometry = current.geometry.withActiveGeometry(current.geometry.activeGeometry().copy(maximumWidthDp = if (it) 0f else 320f)))
                }
                if (active.maximumWidthDp > 0f) slider("底栏宽度", 160f, 600f, active.maximumWidthDp, " dp") {
                    current = current.copy(geometry = current.geometry.withActiveGeometry(current.geometry.activeGeometry().copy(maximumWidthDp = it)))
                }
                toggle("自动高度", "使用当前页面的默认高度", active.heightDp == 0f) {
                    current = current.copy(geometry = current.geometry.withActiveGeometry(current.geometry.activeGeometry().copy(heightDp = if (it) 0f else 54f)))
                }
                if (active.heightDp > 0f) slider("底栏高度", 36f, 80f, active.heightDp, " dp") {
                    current = current.copy(geometry = current.geometry.withActiveGeometry(current.geometry.activeGeometry().copy(heightDp = it)))
                }
            }
        }
        section("参数管理")
        textRow("复制参数", "复制当前预览使用的参数") {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("柔光玻璃参数", current.encode()))
            Toast.makeText(context, "参数已复制", Toast.LENGTH_SHORT).show()
        }
    }
    fun dispose() {
        if (!released) {
            released = true
            if (::compose.isInitialized) compose.disposeComposition()
            owner.dispose()
        }
    }
}
