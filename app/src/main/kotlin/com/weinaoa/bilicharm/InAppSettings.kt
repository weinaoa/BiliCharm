package com.weinaoa.bilicharm

import android.app.*
import android.content.*
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.*
import android.widget.*
import android.text.InputType
import org.json.*
import android.graphics.*
import java.io.*
import java.nio.charset.StandardCharsets
import java.text.DateFormat
import java.util.*
import androidx.core.net.toUri
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**

 * Host-context settings with staged edits and explicit commit/restart.

 */
class InAppSettings {
    private lateinit var host: Context

    private lateinit var context: Context
    private lateinit var widgets: SettingsWidgets

    private var config: Config? = null

    private var draft: SettingsDraft? = null

    private var header: TextView? = null
    private var backButton: View? = null

    private val history: Deque<Page> = ArrayDeque()

    private data class Page(val section: String, val scroll: Int) {
        fun section(): String = section

        fun scroll(): Int = scroll
    }

    private val bindings: MutableMap<String, Runnable> = LinkedHashMap()

    private val fieldRows = LinkedHashMap<String, View>()
    private var saveAction: TextView? = null
    private var resetAction: TextView? = null
    private var searchButton: View? = null
    private var searchTarget: String? = null
    private var searchQuery = ""
    private var searchDialog: AlertDialog? = null

    private var bindingUpdates: Boolean = false
    private var closePrompt: Boolean = false

    private var dialog: Dialog? = null

    private var body: LinearLayout? = null

    private var group: LinearLayout? = null

    private var currentScroll: ScrollView? = null
    private var regularScroll: ScrollView? = null
    private var pageContent: FrameLayout? = null
    private var glassPage: SoftGlassSettingsPage? = null

    private var root: LinearLayout? = null

    private var section: String = "home"
    private var language = "zh-CN"
    private var savingConfig: Config? = null
    private var updateChecking = false
    private var updateStatus = "尚未检查"
    private var latestRelease: ModuleUpdatePolicy.Release? = null

    private var homeScrollPosition: Int = 0

    private var ink: Int = 0
    private var muted: Int = 0
    private var bg: Int = 0
    private var accent: Int = 0
    private var surface: Int = 0
    private var line: Int = 0

    private var dark: Boolean = false

    private val safeInsets: Rect = Rect()
    private var keyboardInset = 0
    private val navigationTouch = NavigationTouchSafety.Reservation()

    constructor(context: Context) {
        this.host = context
        this.context = context
    }

    fun isShowing(): Boolean {
        return ((dialog != null) && (dialog)!!.isShowing())
    }

    private fun dp(value: Int): Int {
        return Math.round((value * context.getResources().getDisplayMetrics().density))
    }

    private fun cardCornerRadius(): Float = dp(10).toFloat()

    @Throws(Exception::class)
    private fun read(): Config {
        return HostSettings.read(context)
    }

    fun show() {
        try {
            config = read()
            draft = SettingsDraft(config!!)
        } catch (e: Exception) {
            message(e.message ?: e.javaClass.simpleName)
            return
        }
        language = config!!.s("APP_LANGUAGE")
        dark = ((config)!!.s("APP_THEME").equals("dark") || (((config)!!.s("APP_THEME").equals("system") && (((host.getResources().getConfiguration().uiMode and 0x30)) == 0x20))))
        context = android.view.ContextThemeWrapper(host, (if (dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar))
        widgets = SettingsWidgets(context, dark, language)
        ink = widgets.ink
        muted = widgets.muted
        bg = widgets.background
        surface = widgets.surface
        accent = widgets.accent
        line = widgets.rule
        dialog = Dialog(context!!)
        (dialog)!!.requestWindowFeature(Window.FEATURE_NO_TITLE)
        (dialog)!!.setOnDismissListener { navigationTouch.release() }
        (dialog)!!.setOnKeyListener(lambda@ { d, key, event -> if ((key == KeyEvent.KEYCODE_BACK)) {
                if ((event.getAction() == KeyEvent.ACTION_UP)) {
                    back()
                }
                return@lambda true
            }
            return@lambda false })
        val window = dialog!!.window
        window?.let(::configureWindow)
        render()
        (dialog)!!.show()
        if ((android.os.Build.VERSION.SDK_INT >= 33)) {
            (dialog)!!.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back)
        }
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        root!!.requestApplyInsets()
    }

    @Suppress("DEPRECATION") // Android 14 and earlier require explicit bar colors and layout flags.
    private fun configureWindow(window: Window) {
        val edge = draft!!.committed().b("NAVIGATION_EDGE_TO_EDGE")
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR)
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        window.setBackgroundDrawable(surface.toDrawable())
        if (Build.VERSION.SDK_INT >= 35) {
            WindowCompat.enableEdgeToEdge(window)
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = if (edge) Color.TRANSPARENT else bg
        }
        if (Build.VERSION.SDK_INT >= 28 && edge) window.navigationBarDividerColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.attributes = window.attributes.apply {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
    }

    private fun tr(value: String) = SettingsText.text(value, language)

    private fun label(value: CharSequence, size: Int, color: Int): TextView {
        var v: TextView = TextView(context)
        v.setText(if (value is String) tr(value) else value)
        v.setTextSize(size.toFloat())
        v.setTextColor(color)
        v.setFontFeatureSettings("kern")
        return v
    }

    private fun text(label: String, size: Int, color: Int): TextView {
        var v: TextView = TextView(context)
        v.setText(tr(label))
        v.setTextSize(size.toFloat())
        v.setTextColor(color)
        v.setPadding(dp(16), dp(12), dp(16), dp(12))
        return v
    }

    private fun startGroup(title: String) {
        body!!.addView(widgets.label(title, 14, accent).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPaddingRelative(dp(4), dp(20), dp(4), dp(10))
        })
        group = card()
    }

    private fun addRow(view: View) {
        val section = group ?: card().also { group = it }
        view.background = RippleDrawable(widgets.ripple, null, Color.WHITE.toDrawable())
        widgets.addCardRow(section, view)
    }

    private fun rowLayout(): LinearLayout = widgets.row()

    private fun rowLabels(row: LinearLayout, title: String, summary: String?) {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        row.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        column.addView(widgets.label(title, 16).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        if (!summary.isNullOrEmpty()) {
            column.addView(widgets.label(summary, 13, muted), LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4)
            })
        }
    }

    private fun row(title: String, summary: String, action: Runnable): LinearLayout {
        var row: LinearLayout = rowLayout()
        rowLabels(row, title, summary)
        var arrow: TextView = label("›", 24, muted)
        arrow.setPadding(dp(12), 0, 0, 0)
        row.addView(arrow)
        row.setOnClickListener(lambda@ { v -> action.run() })
        addRow(row)
        return row
    }

    private fun toolbarAction(value: String, action: Runnable): TextView =
        widgets.action(value, action::run).apply {
            background = RippleDrawable(widgets.ripple, null, Color.WHITE.toDrawable())
        }

    private fun searchAction(): ImageButton = ImageButton(context).apply {
        contentDescription = tr("搜索设置")
        tooltipText = tr("搜索设置")
        setPadding(dp(12), dp(12), dp(12), dp(12))
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        background = RippleDrawable(widgets.ripple, null,
            Color.WHITE.toDrawable())
        setImageDrawable(object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink
                style = Paint.Style.STROKE
                strokeWidth = 2F
                strokeCap = Paint.Cap.ROUND
            }

            override fun draw(canvas: Canvas) {
                canvas.withTranslation(bounds.left.toFloat(), bounds.top.toFloat()) {
                    scale(bounds.width() / 24F, bounds.height() / 24F)
                    drawCircle(10F, 10F, 7F, paint)
                    drawLine(15F, 15F, 21F, 21F, paint)
                }
            }

            override fun getIntrinsicWidth() = dp(24)
            override fun getIntrinsicHeight() = dp(24)
            override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
            override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        })
        setOnClickListener { showSearch() }
    }

    private fun back() {
        if (savingConfig != null) return
        searchTarget = null
        if (history.isEmpty()) {
            close()
            return
        }
        var page: Page = history.pop()
        section = page.section()
        render()
        (currentScroll)!!.post(lambda@ { (currentScroll)!!.scrollTo(0, page.scroll()) })
    }

    private fun showSearch() {
        if (savingConfig != null || searchDialog?.isShowing == true) return
        val search = SettingsSearch.Index(SettingsSearch.entries().filter { EmbeddedModule.supports(it.field.key) }, language)
        val input = EditText(context).apply {
            hint = tr("搜索名称、说明、选项或关键词")
            contentDescription = tr("搜索设置")
            setSingleLine()
            setTextColor(ink)
            setHintTextColor(muted)
            setText(searchQuery)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val results = ScrollView(context).apply { addView(list) }
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), 0)
            addView(widgets.toolbar().apply {
                addView(input, LinearLayout.LayoutParams(0, -2, 1f))
                addView(toolbarAction("×") { input.text.clear() }.apply {
                    contentDescription = tr("清空搜索")
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
            })
            addView(widgets.divider(), LinearLayout.LayoutParams(-1, dp(1)))
            val height = (context.resources.displayMetrics.heightPixels / 3).coerceIn(dp(160), dp(360))
            addView(results, LinearLayout.LayoutParams(-1, height))
        }
        val editor = SettingsDialogBuilder(context, language).setTitle("搜索设置")
            .setView(sheet).setNegativeButton("关闭", null).create()
        val keyboard = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)

        fun renderMatches(value: CharSequence) {
            searchQuery = value.toString()
            list.removeAllViews()
            val matches = search.find(searchQuery)
            if (matches.isEmpty()) {
                val message = if (searchQuery.isBlank()) "输入关键词查找设置" else "没有找到相关设置"
                list.addView(text(message, 14, muted))
            }
            for (entry in matches) {
                val result = widgets.row().apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.START
                    isFocusable = true
                    background = RippleDrawable(widgets.ripple, null, Color.WHITE.toDrawable())
                    addView(widgets.label(entry.category, 12, accent))
                    addView(label(searchHint(entry.field.label), 16, ink).apply {
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setPadding(0, dp(4), 0, 0)
                    })
                    addView(widgets.label(entry.field.help, 13, muted).apply {
                        setPadding(0, dp(4), 0, 0)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    setOnClickListener {
                        keyboard.hideSoftInputFromWindow(input.windowToken, 0)
                        editor.dismiss()
                        locateSearchResult(entry)
                    }
                }
                widgets.addCardRow(list, result)
            }
            results.scrollTo(0, 0)
        }

        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderMatches(s ?: "")
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        input.setOnEditorActionListener { _, _, _ ->
            keyboard.hideSoftInputFromWindow(input.windowToken, 0)
            true
        }
        searchDialog = editor
        renderMatches(searchQuery)
        editor.setOnDismissListener { if (searchDialog === editor) searchDialog = null }
        input.requestFocus()
        editor.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        showEditor(editor)
    }

    private fun locateSearchResult(entry: SettingsSearch.Entry) {
        history.push(Page(section, currentScroll!!.scrollY))
        section = entry.page
        searchTarget = entry.field.key
        render()
        if (entry.navigation) { currentScroll!!.scrollTo(0, 0); return }
        val target = fieldRows[entry.field.key] ?: return
        currentScroll!!.post {
            if (fieldRows[entry.field.key] !== target) return@post
            val bounds = Rect(0, 0, target.width, target.height)
            body!!.offsetDescendantRectToMyCoords(target, bounds)
            currentScroll!!.scrollTo(0, (bounds.top - dp(12)).coerceAtLeast(0))
            val original = target.background
            target.background = GradientDrawable().apply {
                setColor((accent and 0x00ffffff) or 0x18000000)
                setStroke(dp(2), accent)
                cornerRadius = cardCornerRadius()
            }
            target.announceForAccessibility(tr(entry.field.label))
            target.postDelayed({ target.background = original }, 1800)
        }
    }

    private fun searchHint(source: String): CharSequence {
        val text = tr(source)
        val result = android.text.SpannableString(text)
        for (token in SettingsSearch.tokens(searchQuery).distinct()) {
            var from = 0
            while (from < text.length) {
                val at = text.indexOf(token, from, ignoreCase = true)
                if (at < 0) break
                result.setSpan(android.text.style.ForegroundColorSpan(accent), at, at + token.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                result.setSpan(android.text.style.StyleSpan(Typeface.BOLD), at, at + token.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                from = at + token.length
            }
        }
        return result
    }

    private fun close() {
        if (savingConfig != null) return
        if (!(draft)!!.dirty()) {
            (dialog)!!.dismiss()
            return
        }
        if (closePrompt) {
            return
        }
        closePrompt = true
        var prompt: AlertDialog = SettingsDialogBuilder(context, language).setTitle("设置尚未保存").setMessage("本次修改尚未保存，保存并重启 B 站后生效。").setPositiveButton("保存并重启", lambda@ { d, w -> restart() }).setNegativeButton("放弃修改", lambda@ { d, w -> (draft)!!.discard()
            config = (draft)!!.current()
            (dialog)!!.dismiss() }).setNeutralButton("继续编辑", null).create()
        prompt.setOnDismissListener(lambda@ { d -> closePrompt = false })
        showEditor(prompt)
    }

    private fun applyNavigationInsets() {
        val scroll = currentScroll ?: return
        val edge = draft!!.committed().b("NAVIGATION_EDGE_TO_EDGE")
        val bottom = SettingsPageBottomInsets.resolve(edge, safeInsets.bottom, keyboardInset)
        root!!.setPadding(safeInsets.left, safeInsets.top, safeInsets.right, bottom.root)
        scroll.clipToPadding = bottom.scroll == 0
        scroll.setPadding(0, 0, 0, bottom.scroll)
        navigationTouch.place(scroll, bottom.scroll)
    }

    private fun render() {
        group = null
        bindings.clear()
        fieldRows.clear()
        if ((root == null)) {
            root = object : LinearLayout(context) {
                @JvmField val barPaint: Paint = Paint()
                override fun onDraw(canvas: Canvas) {
                    super.onDraw(canvas)
                    barPaint.setColor(surface)
                    canvas.drawRect((0F).toFloat(),(0F).toFloat(), getWidth().toFloat(), getPaddingTop().toFloat(), barPaint)
                }
            }
            (root)!!.setOrientation(LinearLayout.VERTICAL)
            (root)!!.setBackgroundColor(bg)
            (root)!!.setWillNotDraw(false)
            ViewCompat.setOnApplyWindowInsetsListener(root!!) { _, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                val gestureBottom = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
                safeInsets.set(bars.left, bars.top, bars.right, maxOf(bars.bottom, gestureBottom))
                keyboardInset = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                applyNavigationInsets()
                insets
            }
            val toolbar = widgets.toolbar()
            var back: TextView = label("‹", 28, ink)
            back.setGravity(Gravity.CENTER)
            back.setContentDescription(tr("返回"))
            back.setOnClickListener(lambda@ { v -> back() })
            backButton = back
            back.background = RippleDrawable(widgets.ripple, null, Color.WHITE.toDrawable())
            toolbar.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
            header = label((if (section.equals("home")) "BiliCharm" else SettingsPages.title(section)), 20, ink)
            header!!.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            (header)!!.setSingleLine(true)
            (header)!!.setEllipsize(TextUtils.TruncateAt.END)
            toolbar.addView(header, LinearLayout.LayoutParams(0, -2, 1F))
            searchButton = searchAction()
            toolbar.addView(searchButton)
            resetAction = toolbarAction("重置") {
                if (Build.VERSION.SDK_INT >= 33) glassPage?.reset()
            }
            toolbar.addView(resetAction)
            saveAction = toolbarAction(if (language == "en") "Save" else "保存并重启", this::restart).apply {
                contentDescription = tr("保存并重启 B 站")
            }
            toolbar.addView(saveAction)
            toolbar.addView(toolbarAction("×", this::close).apply {
                textSize = 25f
                minWidth = dp(48)
                contentDescription = tr("关闭")
                tooltipText = contentDescription
            })
            root!!.addView(toolbar)
            root!!.addView(widgets.divider(), LinearLayout.LayoutParams(-1, dp(1)))
            var scroll: ScrollView = ScrollView(context)
            scroll.setBackgroundColor(bg)
            scroll.setFillViewport(true)
            currentScroll = scroll
            regularScroll = scroll
            body = LinearLayout(context)
            (body)!!.setOrientation(LinearLayout.VERTICAL)
            (body)!!.setPadding(dp(12), 0, dp(12), dp(24))
            scroll.addView(body)
            pageContent = FrameLayout(context)
            (root)!!.addView(pageContent, LinearLayout.LayoutParams(-1, 0, 1F))
            (dialog)!!.setContentView(root!!)
        } else {
            (body)!!.removeAllViews()
            (header)!!.setText(tr(if (section == "home") "BiliCharm" else SettingsPages.title(section)))
        }
        backButton?.visibility = if (section == "home" && history.isEmpty()) View.GONE else View.VISIBLE
        val editingGlass = Build.VERSION.SDK_INT >= 33 && section == SOFT_GLASS_SETTINGS_PAGE
        resetAction?.visibility = if (editingGlass) View.VISIBLE else View.GONE
        searchButton?.visibility = if (editingGlass) View.GONE else View.VISIBLE
        if (Build.VERSION.SDK_INT >= 33 && editingGlass) {
            val page = glassPage ?: SoftGlassSettingsPage(context, SoftGlassParameters.from(config!!), dark, language) { value ->
                save(SoftGlassParameters.KEY, value.encode())
            }.also { glassPage = it }
            currentScroll = page.scroll
            if (page.view.parent == null) {
                pageContent!!.removeAllViews()
                pageContent!!.addView(page.view, FrameLayout.LayoutParams(-1, -1))
            }
            applyNavigationInsets()
            updateSaveAction()
            return
        }
        if (Build.VERSION.SDK_INT >= 33) glassPage?.dispose()
        glassPage = null
        currentScroll = regularScroll
        if (regularScroll!!.parent == null) {
            pageContent!!.removeAllViews()
            pageContent!!.addView(regularScroll, FrameLayout.LayoutParams(-1, -1))
        }
        applyNavigationInsets()
        updateSaveAction()
        if (section.equals("home")) {
            for ((title, entries) in SettingsPages.categories.groupBy { it.group }) {
                startGroup(title)
                SettingsPages.groups("home").filter { it.title == title }.flatMap { it.visibleFields }.forEach { field ->
                    val key = field.key
                    val entry = SettingsPages.Category(key, field.label, value(field), if (key == "APP_LANGUAGE") "language" else "appearance", title)
                    val row = SettingsNavigationRow(widgets, entry) { edit(field) }
                    addRow(row.view)
                    fieldRows[key] = row.view
                    bindings[key] = Runnable { row.summary.text = SettingsText.option(value(field), language) }
                }
                entries.forEach { category ->
                    addRow(SettingsNavigationRow(widgets, category) { open(category.page) }.view)
                }
            }
            return
        }
        if (section == "更新") updateRows()
        val pageGroups = SettingsPages.groups(section)
        if (pageGroups.isNotEmpty()) {
            SettingsPages.requiredMaster(section)?.takeIf { !config!!.b(it) }?.let { master ->
                val name = Config.FIELDS.single { it.key == master }.label
                note("请先返回开启“$name”，再调整具体设置。")
            }
            pageGroups.forEach { spec ->
                val visibleFields = spec.visibleFields.filter { field ->
                    EmbeddedModule.supports(field.key) &&
                        SettingsPages.visible(field, config!!.b("ADVANCED_USER"), searchTarget)
                }
                if (visibleFields.isNotEmpty() || spec.links.isNotEmpty()) {
                    if (spec.title == section && section == "悬浮控件") group = card() else startGroup(spec.title)
                    for (option in visibleFields) {
                        field(option)
                        for (link in spec.links) {
                            if (link.enabledBy == option.key) detailLink(spec.title, link)
                        }
                    }
                    spec.links.filter { it.enabledBy == null }.forEach { detailLink(spec.title, it) }
                }
            }
            if (section == "关于") about()
            if (section == "评论过滤设置") note("免过滤优先于所有过滤规则。保留主评论时，其内部回复仍独立判断。")
            if (section == "顶栏底栏" && config!!.b("HOME_GLASS_BOTTOM_BAR")) note("使用悬浮底栏时，原生入口配置暂不生效。")
            if (section == "弹幕合并设置") {
                if (config!!.b("ADVANCED_USER")) {
                    startGroup("匹配测试")
                    button("测试两条弹幕", this::preview)
                }
                startGroup("处理记录")
                stats()
            }
            return
        }
        if (section.equals("配置备份")) {
            tools()
            return
        }
        if (section.equals("关于")) {
            about()
            return
        }
        if (section.equals("导航栏适配说明")) {
            navigationGuide()
            return
        }
        if (section == "功能检测") {
            FeatureDiagnosticsPage(widgets, body!!).render()
            return
        }
        if (section.equals("运行诊断")) {
            startGroup("模块运行")
            guideRow("加载状态", BiliCharmModule.statusSummary)
            row("功能检测", "查看各功能的适配情况与执行记录") { open("功能检测") }
            row("运行日志", "标记问题、复制或导出最近的运行日志", lambda@ { DiagnosticLogs.show(HostActions.activity(host), language) })
            return
        }
    }

    private fun guideRow(title: String, summary: String) {
        var row: LinearLayout = rowLayout()
        rowLabels(row, title, summary)
        addRow(row)
    }

    private fun navigationGuide() {
        startGroup("适配范围 · B 站 8.95 竖屏")
        guideRow("主界面", "背景延伸到小白条后方，底栏按钮与列表末项保留安全距离。")
        guideRow("视频简介", "简介与推荐列表延伸到底部，末项可停在小白条上方。")
        guideRow("视频评论", "输入框避开系统手势区，保留原有输入与表情面板。")
        guideRow("动态详情", "正文背景延伸到底部，输入入口与操作按钮留在安全区。")
        guideRow("直播间", "背景延伸到底部，输入框、礼物、聊天与活动卡片同步避让。")
        guideRow("设置页", "B 站与小工具设置的列表延伸到底部，末项保留安全距离。")
        guideRow("其它竖屏页面", "通用处理预留底部安全距离，尚未全部逐项适配。")
        guideRow("滑动时收起底栏", "单独开启后，主界面、动态详情与视频评论上滑收起、下滑恢复，原生与悬浮底栏均适用。")
        guideRow("键盘、全屏与多窗口", "键盘弹出、横屏全屏、画中画或分屏时交回 B 站原有布局。")
        guideRow("关闭沉浸导航栏", "恢复原有布局；已开启的悬浮底栏仍保持导航栏透明。")
        guideRow("安全距离与状态栏", "底部安全距离由系统提供；视频与直播顶部由“沉浸状态栏”单独控制。")
    }

    private fun open(value: String) {
        if (savingConfig != null) return
        searchTarget = null
        history.push(Page(section, (currentScroll)!!.getScrollY()))
        section = value
        render()
        (currentScroll)!!.scrollTo(0, 0)
    }

    private fun dependent(f: Config.Field): Boolean {
        val current = config!!
        return when (f.key) {
            TopBackground.KEY -> Build.VERSION.SDK_INT < 33 && current.s(f.key) == TopBackground.OFF
            BackToTop.X, BackToTop.Y -> Build.VERSION.SDK_INT < 33
            BackToTop.KEY, "HOME_GLASS_TOP_BAR", "HOME_GLASS_BOTTOM_BAR", "VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR", "HOME_FLOATING_GLASS_EFFECTS" ->
                Build.VERSION.SDK_INT < 33 && !current.b(f.key)
            "LIVE_MEDAL_COUNT", "LIVE_MEDAL_AUTO_REFRESH" -> !current.b("LIVE_MEDAL")
            "FULLSCREEN_GESTURE_REVERSE" -> !current.b("FULLSCREEN_GESTURE")
            "REPORT_DETAILS" -> !current.b("REPORT_STATS")
            else -> false
        }
    }

    private fun disabled(f: Config.Field): Boolean {
        if (savingConfig != null) return true
        if (SettingsPages.requiredMaster(SettingsPages.pageFor(f))?.let { !config!!.b(it) } == true) return true
        if (f.key in CommentFilter.keys) return CommentFilter.disabled(config!!, f.key)
        if (f.key == SoftGlassParameters.KEY) return android.os.Build.VERSION.SDK_INT < 33 ||
            !config!!.b("HOME_FLOATING_GLASS_EFFECTS")
        if (f.key == "STATUS_BAR_PROTECTION") return !config!!.b("IMMERSIVE_STATUS_BAR")
        if (f.key == LiveComponent.ITEMS) return !config!!.b(LiveComponent.ENABLED)
        if (SettingsPages.pageFor(f) == SettingsPages.FLOATING_TABS) {
            return Build.VERSION.SDK_INT < 33 || SettingsPages.floatingTabDisabled(config!!, f.key)
        }
        return dependent(f) || (f.key == "HOME_BOTTOM_ITEMS" && !config!!.b("HOME_CUSTOM_BOTTOM_BAR"))
    }

    private fun help(f: Config.Field): String {
        if (f.key == SoftGlassParameters.KEY) return when {
            android.os.Build.VERSION.SDK_INT < 33 -> "需要 Android 13 或更高版本"
            !config!!.b("HOME_FLOATING_GLASS_EFFECTS") -> "开启柔光玻璃材质后可调节"
            else -> "固定预览，调节模糊、折射、配色与尺寸；应用后加入设置草稿"
        }
        if (f.key.equals("FULLSCREEN_GESTURE")) {
            return ("视频与横屏直播：中部" + (if (config!!.b("FULLSCREEN_GESTURE_REVERSE")) "下滑全屏，上滑退出" else "上滑全屏，下滑退出") + "；直播需禁止上下滑切房")
        }
        if ((f.key.equals("DANMU_MARK") || f.key.equals("MARK_STYLE"))) {
            return ("示例：" + Display.markExample(config!!))
        }
        return f.help
    }

    private fun value(f: Config.Field): String {
        if (f.key == LiveComponent.ITEMS) return "${config!!.liveComponents.size} 项"
        if (f.key in CommentFilterOptions.textKeys) return "${CommentFilterOptions.canonical(config!!.s(f.key)).lineSequence().count { it.isNotEmpty() }} 条"
        if (f.key in setOf(CommentFilterOptions.LIKES, CommentFilterOptions.REPLIES) && config!!.n(f.key) < 0) return "关闭"
        if (f.key in setOf(CommentFilterOptions.LIKES, CommentFilterOptions.REPLIES)) return "超过 ${config!!.n(f.key)}"
        if (f.key == CommentFilterOptions.LEVEL) return if (config!!.n(f.key) == 0) "不限" else "Lv${config!!.n(f.key)} 及以上"
        if (f.key == "PLAYER_LONG_PRESS_SPEED_VALUE") return PlayerSpeedPolicy.longPressLabel(PlayerSpeedPolicy.longPressSpeed(config!!))
        var value: String = ((config)!!.values.get(f.key))!!.toString()
        return when (f.key) {
            TopBackground.KEY -> TopBackground.labels[TopBackground.modes.indexOf(value)]
            DanmakuFps.KEY -> DanmakuFps.options.getValue(value)
            MinePageStyle.KEY -> MinePageStyle.label(value)
            SoftGlassParameters.KEY -> "调节与预览"
            "DANMU_MARK" -> when (value) {
                "prefix" -> "前缀"
                "suffix" -> "后缀"
                else -> "关闭"
            }
            "MARK_STYLE" -> Display.mark(3, config!!)
            "APP_LANGUAGE" -> when (value) { "zh-TW" -> "繁體中文"; "en" -> "English"; else -> "简体中文" }
            "IGNORED_UPDATE" -> if (value.isEmpty()) "未忽略任何版本" else "已忽略 $value"
            "APP_THEME" -> when (value) {
                "light" -> "浅色"
                "dark" -> "深色"
                else -> "跟随系统"
            }
            "HOME_GLASS_ACTION" -> (if ((value.equals("none") || !BottomBarPolicy.actionKeys().contains(value))) "关闭" else BottomBarPolicy.name(value))
            "HOME_GLASS_DISPLAY" -> if (value == "icons") "仅显示图标" else "同时显示图标和文字"
            "HOME_GLASS_ICON_STYLE" -> when(value) { "bilibili_default" -> "B 站默认图标"; "bilibili" -> "B 站当前图标（含装扮）"; else -> "HyperModifier 图标" }
            "HOME_GLASS_COLOR_MODE" -> if (value == "custom") "自定义颜色 · ${config!!.s("HOME_GLASS_COLOR")}"
                else FloatingAccent.options.getValue(value)
            else -> (if (f.key.endsWith("_ITEMS")) "${BottomBarPolicy.displayedCount(value)} 项" else (if (f.value is String) ((if (value.isEmpty()) "未设置" else "已设置")) else value))
        }
    }

    private fun fieldSummary(f: Config.Field): String =
        if (f.value is Boolean) help(f)
        else SettingsText.option(value(f), language)

    private fun field(f: Config.Field) {
        if (f.key == BackToTop.X || f.key == BackToTop.Y) return positionSlider(f)
        var box: LinearLayout = rowLayout()
        rowLabels(box, f.label, fieldSummary(f))
        var description: TextView = (((box.getChildAt(0) as LinearLayout)).getChildAt(1) as TextView)
        if (f.value is Boolean) {
            var toggle: Switch = SettingsWidgets(context, dark, language).switch(f.label, (config)!!.b(f.key))
            toggle.setContentDescription(tr(f.label))
            toggle.setChecked((config)!!.b(f.key))
            var p: LinearLayout.LayoutParams = LinearLayout.LayoutParams(-2, -2)
            p.leftMargin = dp(16)
            box.addView(toggle, p)
            toggle.setOnCheckedChangeListener(lambda@ { v, on -> if (!bindingUpdates) {
                    save(f.key, on)
                } })
            box.setOnClickListener(lambda@ { v -> if (!disabled(f)) {
                    toggle.setChecked(!toggle.isChecked())
                } })
            bindings.put(f.key, lambda@ { var off: Boolean = disabled(f)
                box.setAlpha((if (off) .4F else 1F))
                box.setEnabled(!off)
                toggle.setEnabled(!off)
                toggle.setChecked((config)!!.b(f.key))
                description.setText(tr(help(f))) })
        } else {
            var arrow: TextView = label("›", 22, muted)
            arrow.setPadding(dp(8), 0, 0, 0)
            box.addView(arrow)
            box.setOnClickListener(lambda@ { v -> if (!disabled(f)) {
                    edit(f)
                } })
            bindings.put(f.key, lambda@ { var off: Boolean = disabled(f)
                box.setAlpha((if (off) .4F else 1F))
                box.setEnabled(!off)
                description.setText(fieldSummary(f)) })
        }
        addRow(box)
        fieldRows[f.key] = box
        bindingUpdates = true
        try {
            (bindings.get(f.key))!!.run()
        } finally {
            bindingUpdates = false
        }
    }

    private fun positionSlider(f: Config.Field) {
        val format = java.text.NumberFormat.getPercentInstance(Locale.forLanguageTag(language))
        val slider = widgets.sliderRow(f.label, f.max, f.help) { value ->
            if (!bindingUpdates) save(f.key, value)
        }
        addRow(slider.view)
        fieldRows[f.key] = slider.view
        val reset = if (f.key == BackToTop.Y) widgets.action("恢复默认位置") {
            val defaults = Config()
            save(BackToTop.X, defaults.n(BackToTop.X))
            save(BackToTop.Y, defaults.n(BackToTop.Y))
        }.also(::addRow) else null
        bindings[f.key] = Runnable {
            slider.bar.isEnabled = !disabled(f)
            slider.view.alpha = if (slider.bar.isEnabled) 1f else .4f
            slider.bar.progress = config!!.n(f.key)
            slider.amount.text = format.format(slider.bar.progress / 100.0)
            reset?.isEnabled = slider.bar.isEnabled
            reset?.alpha = slider.view.alpha
        }
        bindings.getValue(f.key).run()
    }

    private fun refreshBindings() {
        bindingUpdates = true
        try {
            for (binding in bindings.values) {

                binding.run()
            }
        } finally {
            bindingUpdates = false
        }
        updateSaveAction()
    }

    private fun updateSaveAction() {
        val dirty = draft?.dirty() == true
        saveAction?.isEnabled = dirty && savingConfig == null
        saveAction?.visibility = if (dirty) View.VISIBLE else View.GONE
    }

    private fun detailLink(feature: String, link: SettingsPages.Link) {
        val entry = row(link.title, link.summary, Runnable { open(link.page) })
        entry.contentDescription = tr(link.title)
        bindings["page_${link.page}"] = Runnable {
            val unsupported = section == "悬浮控件" && Build.VERSION.SDK_INT < 33
            val blocked = unsupported || link.enabledBy?.let { !config!!.b(it) } == true
            entry.isEnabled = !blocked
            entry.alpha = if (blocked) .4f else 1f
            ((entry.getChildAt(0) as LinearLayout).getChildAt(1) as TextView).text =
                tr(when {
                    !blocked -> link.summary
                    unsupported -> "需要 Android 13 或更高版本"
                    link.page == SettingsPages.BACK_TO_TOP -> "开启回顶按钮后可设置"
                    link.page == SettingsPages.FLOATING_TABS -> "开启主界面底栏后可设置"
                    else -> "开启$feature 后可设置"
                })
        }
        bindings["page_${link.page}"]!!.run()
    }

    private fun save(key: String, value: Any?) {
        try {
            val definition: Config.Field? = Config.FIELDS.find { it.key == key }
            if (((definition != null) && disabled(definition))) {
                return
            }
            if (key == "PLAYER_LONG_PRESS_SPEED_VALUE") {
                draft!!.replace(PlayerSpeedPolicy.withLongPressSpeed(draft!!.current(), value as Int?))
            } else {
                draft!!.edit(key, value)
            }
            config = (draft)!!.current()
            if (key.equals("ADVANCED_USER")) {
                var position: Int = (currentScroll)!!.getScrollY()
                render()
                (currentScroll)!!.post(lambda@ { (currentScroll)!!.scrollTo(0, position) })
            } else {
                refreshBindings()
            }
        } catch (e: Exception) {
            refreshBindings()
            message(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun choices(f: Config.Field, values: Array<String>, labels: Array<String>) {
        showEditor(SettingsDialogBuilder(context, language).setTitle(f.label).setSingleChoiceItems(labels, values.asList().indexOf((config)!!.s(f.key)), lambda@ { d, i -> save(f.key, values[i])
            d.dismiss() }).setNegativeButton("取消", null).create())
    }

    private fun edit(f: Config.Field) {
        if (f.key == "APP_LANGUAGE") {
            choices(f, arrayOf("zh-CN", "zh-TW", "en"), arrayOf("简体中文", "繁體中文", "English")); return
        }
        if (f.key == "IGNORED_UPDATE") { editIgnoredUpdate(); return }
        if (disabled(f)) return
        if (f.key == DanmakuFps.KEY) {
            choices(f, DanmakuFps.options.keys.toTypedArray(), DanmakuFps.options.values.toTypedArray())
            return
        }
        if (f.key == CommentFilterOptions.LEVEL) {
            showEditor(SettingsDialogBuilder(context, language).setTitle("最低保留等级")
                .setSingleChoiceItems((0..6).map { if (it == 0) "不限等级" else "Lv$it 及以上" }.toTypedArray(), config!!.n(f.key)) { d, i -> save(f.key, i); d.dismiss() }
                .setNegativeButton("取消", null).create())
            return
        }
        if (f.key in setOf(CommentFilterOptions.LIKES, CommentFilterOptions.REPLIES)) {
            editExemptionThreshold(f)
            return
        }
        if (f.key == TopBackground.KEY) {
            choices(f, TopBackground.modes.toTypedArray(), TopBackground.labels.toTypedArray())
            return
        }
        if (f.key == MinePageStyle.KEY) {
            choices(f, MinePageStyle.modes.toTypedArray(), MinePageStyle.labels.toTypedArray())
            return
        }
        if (f.key == "PLAYER_LONG_PRESS_SPEED_VALUE") {
            val current = PlayerSpeedPolicy.longPressSpeed(config!!)
            val values = PlayerSpeedPolicy.longPressChoices(current)
            showEditor(SettingsDialogBuilder(context, language).setTitle(f.label).setSingleChoiceItems(
                values.map(PlayerSpeedPolicy::longPressLabel).toTypedArray(),
                values.indexOf(current)
            ) { dialog, index -> save(f.key, values[index]); dialog.dismiss() }
                .setNegativeButton("取消", null).create())
            return
        }
        if (f.key == SoftGlassParameters.KEY && Build.VERSION.SDK_INT >= 33) {
            open(SOFT_GLASS_SETTINGS_PAGE)
            return
        }
        if (dependent(f)) {
            return
        }
        if (f.key == LiveComponent.ITEMS) {
            liveComponents(f)
            return
        }
        if ((f.key.equals("HOME_BOTTOM_ITEMS") || f.key.equals("HOME_GLASS_ITEMS"))) {
            bottomItems(f)
            return
        }
        if (f.key.equals("HOME_GLASS_ACTION")) {
            var values: Array<String> = BottomBarPolicy.actionKeys().toTypedArray()
            var labels: Array<String> = values.map { k -> if (k == "none") "关闭独立按钮" else BottomBarPolicy.name(k) }.toTypedArray()
            var selected: Int = values.asList().indexOf((config)!!.s(f.key))
            showEditor(SettingsDialogBuilder(context, language).setTitle(f.label).setSingleChoiceItems(labels, maxOf(0, selected), lambda@ { d, i -> save(f.key, values[i])
                d.dismiss() }).setNegativeButton("取消", null).create())
            return
        }
        if (f.key == "HOME_GLASS_DISPLAY") {
            choices(f, arrayOf("icons", "both"), arrayOf("仅显示图标", "同时显示图标和文字"))
            return
        }
        if (f.key=="HOME_GLASS_ICON_STYLE") {
            choices(f,arrayOf("bilibili_default","bilibili","hypermodifier"),arrayOf("B 站默认图标","B 站当前图标（含装扮）","HyperModifier 图标"))
            return
        }
        if (f.key == "HOME_GLASS_COLOR_MODE") {
            val modes = FloatingAccent.options.keys.toList()
            val labels = FloatingAccent.options.values.toTypedArray()
            showEditor(SettingsDialogBuilder(context, language).setTitle(f.label)
                .setSingleChoiceItems(labels, modes.indexOf(config!!.s(f.key))) { dialog, i ->
                    dialog.dismiss()
                    if (modes[i] == "custom") colorPicker() else save(f.key, modes[i])
                }.setNegativeButton("取消", null).create())
            return
        }
        if (f.key.equals("APP_THEME")) {
            choices(f, arrayOf("system", "light", "dark"), arrayOf("跟随系统", "浅色", "深色"))
            return
        }
        if (f.key.equals("DANMU_MARK")) {
            var marker: String = Display.mark(3, config!!)
            choices(f, arrayOf("prefix", "suffix", "off"), arrayOf((("前缀 — " + marker) + "这段好看"), ("后缀 — 这段好看" + marker), "关闭"))
            return
        }
        if (f.key.equals("MARK_STYLE")) {
            choices(f, arrayOf("x", "multiply", "square", "round", "subscript"), arrayOf("[x3]", "[×3]", "[3]", "(3)", "₍₃₎"))
            return
        }
        var input: EditText = EditText(context)
        input.contentDescription = tr(f.label + "输入")
        input.setText(((config)!!.values.get(f.key))!!.toString())
        var number: Boolean = f.value is Int
        input.setInputType((if (number) (InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED) else (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)))
        if (!number) {
            input.setMinLines(3)
        }
        if (f.key in CommentFilterOptions.textKeys) {
            input.maxLines = 8
            input.gravity = Gravity.TOP or Gravity.START
            input.imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
            input.setHorizontallyScrolling(false)
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { input.error = null }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        val inputBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), dp(8))
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        var editor: AlertDialog = SettingsDialogBuilder(context, language).setTitle(f.label).setMessage(f.help).setView(inputBox).setNegativeButton("取消", null).setPositiveButton("应用", null).create()
        editor.setOnShowListener(lambda@ { v -> editor.getButton(-1).setOnClickListener(lambda@ { w -> try {
                var value: Any? = if (number) Integer.parseInt(input.text.toString())
                    else if (f.key in CommentFilterOptions.textKeys) CommentFilterOptions.canonical(input.text.toString())
                    else input.text.toString()
                (config)!!.with(f.key, value)
                save(f.key, value)
                editor.dismiss()
            } catch (e: Exception) {
                input.setError(e.message?.let(::tr))
            } }) })
        showEditor(editor)
    }

    private fun choiceTint(): ColorStateList {
        return ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(line, accent, muted))
    }

    private fun editExemptionThreshold(field: Config.Field) {
        val ui = SettingsWidgets(context, dark, language)
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val on = ui.switch("启用${field.label}", config!!.n(field.key) >= 0).apply { text = tr("启用") }
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            contentDescription = tr(field.label + "数量阈值")
            hint = tr("输入数量")
            setText(String.format(Locale.ROOT, "%d", config!!.n(field.key).coerceAtLeast(0)))
        }
        val hint = ui.label(if (field.key == CommentFilterOptions.LIKES) "赞数超过此值时保留评论" else "回复数超过此值时保留主评论", 13, muted)
        fun enabled() { input.isEnabled = on.isChecked; input.alpha = if (on.isChecked) 1f else .4f }
        on.setOnCheckedChangeListener { _, _ -> enabled() }
        box.addView(on); box.addView(hint); box.addView(input)
        enabled()
        val editor = SettingsDialogBuilder(context, language).setTitle(field.label).setView(box)
            .setNegativeButton("取消", null).setPositiveButton("应用", null).create()
        editor.setOnShowListener {
            editor.getButton(-1).setOnClickListener {
                val value = if (on.isChecked) input.text.toString().toIntOrNull() else -1
                if (value == null || value < -1 || (on.isChecked && value < 0)) input.error = "请输入有效的非负整数"
                else { save(field.key, value); editor.dismiss() }
            }
        }
        showEditor(editor)
    }

    private fun showEditor(editor: AlertDialog) {
        CommentRuleStyle(accent, muted).show(editor)
    }

    private fun liveComponents(field: Config.Field) {
        val selected = config!!.liveComponents.toMutableSet()
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for ((title, items) in LiveComponent.entries.groupBy { it.section }) {
            list.addView(text(title, 14, accent))
            for (item in items) {
                val row = widgets.row()
                rowLabels(row, item.label, item.help)
                val choice = CheckBox(context).apply {
                    contentDescription = tr(item.label)
                    buttonTintList = choiceTint()
                    isChecked = item in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(item) else selected.remove(item)
                    }
                }
                row.addView(choice, LinearLayout.LayoutParams(dp(48), dp(48)))
                row.setOnClickListener { choice.toggle() }
                widgets.addCardRow(list, row)
            }
        }
        val editor = SettingsDialogBuilder(context, language).setTitle(field.label)
            .setView(ScrollView(context).apply { addView(list) })
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ -> save(field.key, LiveComponent.encode(selected)) }
            .create()
        showEditor(editor)
    }

    private fun bottomItems(field: Config.Field) {
        val previous = config!!.s(field.key)
        val order = BottomBarPolicy.editorOrder(previous).toMutableList()
        val selected = BottomBarPolicy.parse(previous).intersect(order.toSet()).toMutableSet()
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context).apply { addView(list) }

        fun renderEntries() {
            val oldFocus = list.findFocus()?.tag
            list.removeAllViews()
            order.forEachIndexed { index, key ->
                val name = tr(BottomBarPolicy.name(key))
                val row = widgets.row()
                row.addView(CheckBox(context).apply {
                    text = name
                    setTextColor(ink)
                    buttonTintList = choiceTint()
                    isChecked = key in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(key) else selected.remove(key)
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                for (step in listOf(-1, 1)) {
                    val target = index + step
                    val move = toolbarAction(if (step < 0) "↑" else "↓") {
                        order.removeAt(index)
                        order.add(target, key)
                        renderEntries()
                    }.apply {
                        tag = key to step
                        contentDescription = "$name " + tr(if (step < 0) "上移" else "下移")
                        isEnabled = target in order.indices
                        if (!isEnabled) alpha = .35f
                    }
                    row.addView(move, LinearLayout.LayoutParams(dp(48), dp(48)))
                    if (move.tag == oldFocus && move.isEnabled) move.requestFocus()
                }
                widgets.addCardRow(list, row)
            }
        }

        renderEntries()
        val editor = SettingsDialogBuilder(context, language).setTitle(field.label)
            .setMessage("勾选要显示的入口，用上下箭头排序。至少保留两个页面入口；无法添加 B 站未提供的入口。")
            .setView(scroll).setNegativeButton("取消", null).setPositiveButton("确定", null).create()
        editor.setOnShowListener {
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (selected.count { it != "publish" } < 2) {
                    toast("至少保留两个页面入口")
                    return@setOnClickListener
                }
                val value = BottomBarPolicy.mergeEdit(previous, order.toSet(), order.filter(selected::contains))
                save(field.key, value)
                editor.dismiss()
            }
        }
        showEditor(editor)
    }

    private fun colorPicker() {
        val f = Config.FIELDS.single { it.key == "HOME_GLASS_COLOR" }
        var content: LinearLayout = LinearLayout(context)
        content.setOrientation(LinearLayout.VERTICAL)
        content.setPadding(dp(20), dp(8), dp(20), dp(8))
        var sample: View = View(context)
        content.addView(sample, LinearLayout.LayoutParams(-1, dp(44)))
        var code: EditText = EditText(context)
        code.setInputType(((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        code.setTypeface(Typeface.MONOSPACE)
        code.setSingleLine(true)
        code.setTextColor(ink)
        code.setHint("#RRGGBB")
        code.contentDescription = tr("颜色代码")
        content.addView(code)
        var hsv: FloatArray = FloatArray(3)
        Color.colorToHSV(config!!.s(f.key).toColorInt(), hsv)
        var writing: BooleanArray = booleanArrayOf(false)
        var sliders: Array<SeekBar?> = arrayOfNulls<SeekBar>(3)
        var paletteRef: Array<View?> = arrayOfNulls<View>(1)
        var update: Runnable = Runnable(lambda@ { var color: Int = Color.HSVToColor(hsv)
            sample.setBackgroundColor(color)
            writing[0] = true
            code.setText(String.format(java.util.Locale.ROOT, "#%06X", (color and 0xffffff)))
            writing[0] = false
            if ((paletteRef[0] != null)) {
                (paletteRef[0])!!.invalidate()
            } })
        var palette: View = object : View(context) {
            @JvmField val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
            @JvmField val hueValues: FloatArray = floatArrayOf((0F).toFloat(),(1F).toFloat(), 1F)
            @JvmField var gradient: Shader? = null
            @JvmField var gradientHue: Int = 0
            @JvmField var gradientWidth: Int = 0
            @JvmField var gradientHeight: Int = 0
            fun prepareGradient(hue: Int) {
                var horizontal: Shader = LinearGradient(0F, 0F, getWidth().toFloat(), 0F, Color.WHITE, hue, Shader.TileMode.CLAMP)
                var vertical: Shader = LinearGradient(0F, 0F, 0F, getHeight().toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
                gradient = ComposeShader(horizontal, vertical, PorterDuff.Mode.SRC_OVER)
                gradientHue = hue
                gradientWidth = getWidth()
                gradientHeight = getHeight()
            }
            override fun onDraw(c: Canvas) {
                hueValues[0] = hsv[0]
                var hue: Int = Color.HSVToColor(hueValues)
                if (((((gradient == null) || (gradientHue != hue)) || (gradientWidth != getWidth())) || (gradientHeight != getHeight()))) {
                    prepareGradient(hue)
                }
                paint.setShader(gradient)
                c.drawRect((0F).toFloat(),(0F).toFloat(), getWidth().toFloat(), getHeight().toFloat(), paint)
                paint.setShader(null)
                paint.setColor(Color.WHITE)
                paint.setStyle(Paint.Style.STROKE)
                paint.setStrokeWidth((dp(2)).toFloat())
                c.drawCircle((hsv[1] * getWidth()), (((1 - hsv[2])) * getHeight()), (dp(6)).toFloat(), paint)
                paint.setStyle(Paint.Style.FILL)
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (((e.getActionMasked() == MotionEvent.ACTION_DOWN) || (e.getActionMasked() == MotionEvent.ACTION_MOVE))) {
                    (getParent())!!.requestDisallowInterceptTouchEvent(true)
                    hsv[1] = (maxOf(0f, minOf(1f, (e.getX() / maxOf(1, getWidth()))))).toFloat()
                    hsv[2] = ((1F - maxOf(0f, minOf(1f, (e.getY() / maxOf(1, getHeight()))))).toFloat())
                    run {
                        var i: Int = 1
                        while ((i < 3)) {
                            if ((sliders[i] != null)) {
                                (sliders[i])!!.setProgress(Math.round((hsv[i] * 100)))
                            }
                            i++
                        }
                    }
                    update.run()
                    invalidate()
                    return true
                }
                if ((e.getActionMasked() == MotionEvent.ACTION_UP)) {
                    performClick()
                    return true
                }
                return true
            }
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }
        }
        palette.setContentDescription("颜色调色盘")
        content.addView(palette, LinearLayout.LayoutParams(-1, dp(130)))
        paletteRef[0] = palette
        run {
            var i: Int = 0
            while ((i < 3)) {
                var channel: Int = i
                content.addView(label(arrayOf("色相", "饱和度", "亮度")[i], 13, muted))
                var slider: SeekBar = SeekBar(context)
                sliders[i] = slider
                slider.setMax((if ((i == 0)) 360 else 100))
                slider.setProgress(Math.round((if ((i == 0)) hsv[0] else (hsv[i] * 100))))
                slider.setContentDescription(arrayOf("色相", "饱和度", "亮度")[i])
                slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(s: SeekBar) {

                    }
                    override fun onStopTrackingTouch(s: SeekBar) {

                    }
                    override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                        if (user) {
                            hsv[channel] = (if ((channel == 0)) p.toFloat() else (p / 100F))
                            update.run()
                        }
                    }
                })
                content.addView(slider)
                i++
            }
        }
        code.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence, st: Int, count: Int, after: Int) {

            }
            override fun onTextChanged(s: CharSequence, st: Int, before: Int, count: Int) {
                if (writing[0]) {
                    return
                }
                var value: String = s.toString()
                if ((value)!!.matches(Regex("#?[0-9a-fA-F]{6}"))) {
                    Color.colorToHSV((if (value!!.startsWith("#")) value else "#$value").toColorInt(), hsv)
                    sample.setBackgroundColor(Color.HSVToColor(hsv))
                    run {
                        var i: Int = 0
                        while ((i < 3)) {
                            (sliders[i])!!.setProgress(Math.round((if ((i == 0)) hsv[0] else (hsv[i] * 100))))
                            i++
                        }
                    }
                    code.setError(null)
                    palette.invalidate()
                }
            }
            override fun afterTextChanged(e: android.text.Editable) {

            }
        })
        update.run()
        var editor: AlertDialog = SettingsDialogBuilder(context, language).setTitle(f.label).setView(content).setNegativeButton("取消", null).setPositiveButton("确定", null).create()
        editor.setOnShowListener(lambda@ { v -> editor.getButton(-1).setOnClickListener(lambda@ { w -> var value: String = code.getText().toString().trim()
            if (!(value)!!.startsWith("#")) {
                value = ("#" + value)
            }
            try {
                // Cancel leaves both the previous mode and its saved swatch untouched.
                if (save(FloatingAccent.custom(config!!, value))) refreshBindings()
                editor.dismiss()
            } catch (e: Exception) {
                code.setError(e.message?.let(::tr))
            } }) })
        showEditor(editor)
    }

    private fun restart() {
        if (savingConfig != null) return
        try {
            if (EmbeddedModule.active) {
                val sent = config!!
                HostSettings.replace(host, sent)
                finishSave(sent)
                return
            }
            savingConfig = config!!
            HostSettings.beginForegroundSave()
            updateSaveAction()
            val intent = Intent(SettingsSaveContract.ACTION).setClassName(BuildConfig.APPLICATION_ID,
                "${BuildConfig.APPLICATION_ID}.SettingsBridgeActivity").putExtra("config", SettingsStore.encode(config!!))
            HostActions.document(host, intent, 12, this::onActivityResult)
        } catch (error: Exception) {
            savingConfig = null
            HostSettings.cancelForegroundSave()
            updateSaveAction()
            message("保存或重启失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun save(value: Config): Boolean {
        if (savingConfig != null) return false
        (draft)!!.replace(value)
        config = (draft)!!.current()
        updateSaveAction()
        return true
    }

    private fun button(label: String, action: Runnable) {
        row(label, "", action)
    }

    private fun note(value: String) {
        (body)!!.addView(text(value, 12, muted))
    }

    private fun card(): LinearLayout = widgets.card().also { card ->
        body!!.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
    }

    private fun startActivityForResult(intent: Intent, request: Int) {
        try {
            HostActions.document(host, intent, request, this::onActivityResult)
        } catch (e: Exception) {
            message(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun toast(value: String) {
        Toast.makeText(context, tr(value), Toast.LENGTH_LONG).show()
    }

    private fun tools() {
        startGroup("整个模块的配置")
        row("导出配置到文件", "导出当前已保存的全部设置", lambda@ { var i: Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "bilicharm-settings.json")
            startActivityForResult(i, 10) })
        row("从配置文件导入", "载入后点击“保存并重启”生效", lambda@ { var i: Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            startActivityForResult(i, 11) })
        note("配置仅保存在本机。文件不含账号凭据、统计记录或直播点赞记录。导入文件未提供的字段保留当前值；文件上限为 512 KB。")
    }

    private fun link(name: String, url: String) {
        row(name, url, lambda@ { try {
                host.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            } catch (e: Exception) {
                message(("无法打开链接：" + e.message))
            } })
    }

    private fun about() {
        startGroup("BiliCharm")
        guideRow("版本", (BuildConfig.VERSION_NAME + " · libxposed API 102"))
        guideRow("适配版本", "官方哔哩哔哩 8.95.0。悬浮控件需要 Android 13 及以上。")
        startGroup("项目")
        link("仓库", ModuleUpdatePolicy.REPOSITORY)
        link("交流", ModuleUpdatePolicy.REPOSITORY)
        startGroup("参考项目")
        link("pakku · 弹幕合并", "https://github.com/xmcp/pakku.js")
        link("bilibili-cleaner · 评论过滤", "https://github.com/festoney8/bilibili-cleaner")
        link("PiliPlus · 播放手势与交互", "https://github.com/bggRGjQaUbCoE/PiliPlus")
        link("HyperModifier · 柔光玻璃底栏", "https://github.com/AritxOnly/HyperModifier")
        link("Bilibili Evolved · 弹幕空降", "https://github.com/the1812/Bilibili-Evolved")
        link("bili-medal-sign · 粉丝勋章保活", "https://github.com/magicFeirl/bili-medal-sign")
    }

    private fun updateRows() {
        startGroup("版本更新")
        guideRow("当前版本", BuildConfig.VERSION_NAME)
        val check = row("检查更新", updateStatus, Runnable { checkUpdate() })
        check.isEnabled = !updateChecking
        check.alpha = if (updateChecking) .4f else 1f
        link("更新源", ModuleUpdatePolicy.REPOSITORY)
        latestRelease?.let { release -> row("查看发布页面", release.tag, Runnable { openUpdate(release) }) }
    }

    private fun openUpdate(release: ModuleUpdatePolicy.Release) {
        try { host.startActivity(Intent(Intent.ACTION_VIEW, release.url.toUri())) }
        catch (error: Exception) { message("无法打开链接：${error.javaClass.simpleName}") }
    }

    private fun checkUpdate() {
        if (updateChecking) return
        updateChecking = true
        updateStatus = "正在检查更新…"
        render()
        Thread({
            val result = ModuleUpdate.check()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                updateChecking = false
                if (dialog?.isShowing != true) return@post
                updateStatus = when (result) {
                    ModuleUpdate.Result.Unavailable -> "尚无可读取的公开发布信息，可打开仓库查看"
                    ModuleUpdate.Result.RateLimited -> "请求过于频繁，请稍后再试"
                    is ModuleUpdate.Result.Failed -> "检查失败：${result.reason}"
                    is ModuleUpdate.Result.Available -> {
                        latestRelease = result.release
                        when (ModuleUpdatePolicy.notice(result.release, BuildConfig.VERSION_NAME, config!!.s("IGNORED_UPDATE"))) {
                            ModuleUpdatePolicy.Notice.CURRENT -> "当前已是最新版本"
                            ModuleUpdatePolicy.Notice.IGNORED -> "已忽略 ${result.release.tag}"
                            ModuleUpdatePolicy.Notice.NEW -> "发现新版本 ${result.release.tag}"
                        }
                    }
                }
                if (section == "更新") {
                    render()
                    val release = latestRelease
                    if (result is ModuleUpdate.Result.Available && release != null &&
                        ModuleUpdatePolicy.notice(release, BuildConfig.VERSION_NAME, config!!.s("IGNORED_UPDATE")) == ModuleUpdatePolicy.Notice.NEW) {
                        SettingsDialogBuilder(context, language).setTitle("发现新版本").setMessage(release.tag)
                            .setPositiveButton("查看更新") { _, _ -> openUpdate(release) }
                            .setNeutralButton("忽略此版本") { _, _ -> save("IGNORED_UPDATE", release.tag); render() }
                            .setNegativeButton("稍后", null).show()
                    }
                }
            }
        }, "bilicharm-update").apply { isDaemon = true; start() }
    }

    private fun editIgnoredUpdate() {
        val release = latestRelease
        val items = mutableListOf<String>()
        if (release != null && ModuleUpdatePolicy.newer(release.tag, BuildConfig.VERSION_NAME)) items += "忽略 ${release.tag}"
        if (config!!.s("IGNORED_UPDATE").isNotEmpty()) items += "取消忽略"
        if (items.isEmpty()) { message("先检查更新，发现新版本后可选择忽略。"); return }
        SettingsDialogBuilder(context, language).setTitle("忽略更新").setItems(items.toTypedArray()) { _, index ->
            save("IGNORED_UPDATE", if (items[index] == "取消忽略") "" else release!!.tag)
        }.setNegativeButton("取消", null).show()
    }

    private fun importText(text: String) {
        try {
            var imported: SettingsStore.Imported = SettingsStore.decode(text, config!!)
            var skipped: String = (if (imported.skipped().isEmpty()) "全部字段均可识别。" else ("以下字段未支持，将跳过：\n" + java.lang.String.join("、", imported.skipped())))
            SettingsDialogBuilder(context, language).setTitle("配置检查通过").setMessage((skipped + "\n载入后，文件中支持的设置会覆盖本次编辑中的对应项；文件未包含的设置保持当前值。点击“保存并重启”后生效。")).setPositiveButton("载入待保存设置", lambda@ { d, w -> if (save(imported.config())) {
                    render()
                    toast("已载入，点击“保存并重启”后生效")
                } }).setNegativeButton("取消", null).show()
        } catch (e: Exception) {
            SettingsDialogBuilder(context, language).setTitle("未导入，原设置已保留").setMessage(e.message).setPositiveButton("知道了", null).show()
        }
    }

    private fun finishSave(sent: Config) {
        draft!!.saved()
        if (!sent.b("REPORT_DETAILS")) HostStats.hideDetails(host)
        HostActions.restart(host)
    }

    private fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == 12) {
            val sent = savingConfig ?: return
            savingConfig = null
            try {
                check(result == Activity.RESULT_OK && data?.getStringExtra("digest") == SettingsSaveContract.digest(SettingsStore.encode(sent))) {
                    data?.getStringExtra("error") ?: "模块未确认保存，请重试"
                }
                HostSettings.confirmed(host, sent, data!!.getLongExtra("revision", 0))
                finishSave(sent)
            } catch (error: Exception) {
                HostSettings.cancelForegroundSave()
                updateSaveAction()
                message("保存或重启失败：${error.message ?: error.javaClass.simpleName}")
            }
            return
        }
        if (result != Activity.RESULT_OK || data?.data == null) {
            return
        }
        try {
            if ((request == 10)) {
                context.getContentResolver().openOutputStream((data)!!.getData()!!).use { out ->
                    run {
                        out!!.write(SettingsStore.encode((draft)!!.committed()).toByteArray(StandardCharsets.UTF_8))
                    }
                }
                toast("已导出")
            } else {
                if ((request == 11)) {
                    context.getContentResolver().openInputStream((data)!!.getData()!!).use { `in` ->
                        importText(SettingsStore.readConfigText(`in` ?: throw IOException("无法打开配置文件")))
                    }
                }
            }
        } catch (e: Exception) {
            toast(("操作失败：" + e.message))
        }
    }

    private fun preview() {
        var l: LinearLayout = LinearLayout(context)
        l.setOrientation(LinearLayout.VERTICAL)
        l.setPadding(dp(20), 0, dp(20), 0)
        var a: EditText = EditText(context)
        var b: EditText = EditText(context)
        a.setHint(tr("第一条弹幕"))
        b.setHint(tr("第二条弹幕（1 秒后）"))
        l.addView(a)
        l.addView(b)
        var dialog: AlertDialog = SettingsDialogBuilder(context, language).setTitle("测试弹幕匹配（两条均为滚动弹幕）").setView(l).setPositiveButton("测试", null).setNegativeButton("关闭", null).create()
        (dialog)!!.setOnShowListener(lambda@ { v -> (dialog)!!.getButton(-1).setOnClickListener(lambda@ { w -> var items: MutableList<Merger.Item> = Arrays.asList(Merger.Item(0, 0, 1, 0, a.getText().toString()), Merger.Item(1, 1000, 1, 0, b.getText().toString()))
            var result = Merger.run(items, Merger.Options(config!!))
            var msg = StringBuilder(tr("输出 ") + result.groups().size + tr(" 条；屏蔽 ") + result.stats().blacklisted + tr(" 条\n"))
            for (g in result.groups()) {

                msg.append(g.count).append(" × ").append(g.text(config!!)).append('\n')
            }
            AlertDialog.Builder(context).setTitle(tr("测试结果")).setMessage(msg).setPositiveButton(tr("确定"), null).show() }) })
        (dialog)!!.show()
    }

    private fun stats() {
        var p = HostStats.prefs(context)
        var time: Long = p.getLong("updated", 0)
        if ((time == 0L)) {
            note("暂无处理记录。保存并开启弹幕处理和统计后，重新打开有弹幕的视频，等待几秒再点击“刷新统计”。")
        } else {
            var summary: LinearLayout = card()
            (summary)!!.addView(text((("累计收到 " + p.getLong("responses", 0)) + " 份报告"), 20, ink))
            (summary)!!.addView(text("${p.getLong("input", 0)} → ${p.getLong("output", 0)} 条弹幕", 23, accent))
            (summary)!!.addView(text(("最近报告：" + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.forLanguageTag(language)).format(Date(time))), 12, muted))
            try {
                var j: JSONObject = JSONObject(p.getString("last", "{}"))
                var latest: LinearLayout = card()
                latest.addView(text("最近一次弹幕数据响应", 18, ink))
                latest.addView(text((((((("输入 " + j.optInt("input")) + "  /  输出 ") + j.optInt("output")) + "  /  耗时 ") + j.optLong("elapsedMs")) + " ms"), 15, ink))
                latest.addView(text(((((((((((((((((((((((("合并减少 " + j.optInt("merged")) + " · 黑名单 ") + j.optInt("blacklisted")) + " · 密度丢弃 ") + j.optInt("dropped")) + "\n白名单 ") + j.optInt("whitelisted")) + " · 跳过类型 ") + j.optInt("ignored")) + " · 替换命中 ") + j.optInt("forced")) + "\n放大 ") + j.optInt("enlarged")) + " · 缩小 ") + j.optInt("shrunk")) + " · 转滚动 ") + j.optInt("scrolled")) + "\n最大合并数 ") + j.optInt("maxCombo")) + " · 最大估算密度 ") + String.format(Locale.ROOT, "%.1f", j.optDouble("maxDensity"))) + "\n候选数达到上限 ") + j.optInt("candidateLimited")), 14, muted))
                (body)!!.addView(Histogram(j), LinearLayout.LayoutParams(-1, dp(180)))
                note("灰色：处理前；粉色：处理后。每格表示 10 秒，最多展示 20 分钟，超出部分计入最后一格。")
                var details: String = j.optString("details", "")
                if (!details.isEmpty()) {
                    var c: LinearLayout = card()
                    c.addView(text("最近合并明细", 18, ink))
                    var t: TextView = TextView(context).apply { text = details; textSize = 14f; setTextColor(muted); setPadding(dp(16), dp(12), dp(16), dp(12)) }
                    t.setTextIsSelectable(true)
                    c.addView(t)
                }
            } catch (e: JSONException) {
                note(("报告格式异常：" + e.message))
            }
        }
        startGroup("统计操作")
        button("刷新统计", lambda@ { render() })
        button("清空统计与明细", lambda@ { HostStats.clear(context)
            render() })
        note("每次收到弹幕数据记一份报告，预加载或重复请求可能重复计数；繁忙时可能漏记。统计不代表视频数量。合并明细需单独开启，所有记录保存在本机。")
    }

    private inner class Histogram : View {
        lateinit var data: JSONObject

        @JvmField val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)

        constructor(j: JSONObject) : super(this@InAppSettings.context) {

            data = j
            setContentDescription("最近响应的处理前后弹幕数量图")
        }

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val a: JSONArray? = (data)!!.optJSONArray("before")
            val b: JSONArray? = (data)!!.optJSONArray("after")
            if (((a == null) || (b == null))) {
                return
            }
            var count: Int = 1
            var max: Int = 1
            run {
                var i: Int = 0
                while ((i < a.length())) {
                    if (((a.optInt(i) > 0) || (b.optInt(i) > 0))) {
                        count = (i + 1)
                    }
                    max = maxOf(max, maxOf(a.optInt(i), b.optInt(i)))
                    i++
                }
            }
            var base: Float = (((getHeight() - dp(28))).toFloat()).toFloat()
            var w: Float = (((getWidth() - dp(8))) / (count).toFloat())
            run {
                var i: Int = 0
                while ((i < count)) {
                    paint.setColor(0xffced2db.toInt())
                    c.drawRect((i * w), (base - ((a.optInt(i) * ((base - dp(16)))) / max)), ((((i + 1)) * w) - 1), base, paint)
                    paint.setColor(accent)
                    c.drawRect(((i * w) + (w * .25F)), (base - ((b.optInt(i) * ((base - dp(16)))) / max)), ((((i + 1)) * w) - (w * .25F)), base, paint)
                    i++
                }
            }
            paint.setColor(muted)
            paint.setTextSize((dp(11)).toFloat())
            c.drawText(("峰值 " + max), (0F).toFloat(),(dp(12)).toFloat(), paint)
            c.drawText("${data!!.optInt("binStart") * 10}s", (0F).toFloat(), ((getHeight() - dp(7))).toFloat(), paint)
            var end: String = "${(data!!.optInt("binStart") + count) * 10}s"
            c.drawText(end, ((getWidth() - paint.measureText(end)) - dp(4)), ((getHeight() - dp(7)).toFloat()), paint)
        }
    }

    private fun message(value: String) {
        SettingsDialogBuilder(context, language).setTitle("BiliCharm").setMessage(value).setPositiveButton("确定", null).show()
    }
}
