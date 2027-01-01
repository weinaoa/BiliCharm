// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.children

/** Track the active page independently from the native header and its fullscreen controls. */
internal class SuperChatEntry(
    private val activity: Activity,
    private val history: SuperChatHistory,
    private val playerRoom: (View) -> Long,
    private val language: String
) : ViewTreeObserver.OnGlobalLayoutListener {
    private val root = activity.findViewById<View>(android.R.id.content)
    private val observer = root.viewTreeObserver
    private fun id(name: String) = activity.resources.externalIdentifier(name, "id", activity.packageName)
        .also { require(it != 0) }
    private val pagerId = id("rv_room_list")
    private val playerId = id("player_biz_container")
    private val bounds = Rect()
    private var currentPage: View? = null
    private var attached = false
    private var room = 0L
    private var panel: SuperChatPanel? = null
    private var landscape = false
    private val title = SettingsText.text("SC 面板", language)
    private val button = object : TextView(activity) {
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffff526c.toInt() }
        var unread = 0

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (unread > 0) canvas.drawCircle(width - height * .24f, height * .28f, height * .105f, dot)
        }
    }.apply {
        text = SettingsText.text("SC", language)
        minWidth = Math.round(36 * resources.displayMetrics.density)
        contentDescription = title
        setOnClickListener { open() }
    }

    init {
        observer.addOnGlobalLayoutListener(this)
        onGlobalLayout()
    }

    private fun open() {
        runCatching {
            val previous = room
            place()
            if (room <= 0 || room != previous || !button.isShown || panel != null || activity.isFinishing) return
            val sheet = SuperChatPanel(activity, history, room, language, landscape)
            sheet.show {
                panel = null
                badge()
            }
            panel = sheet
            badge()
        }.onFailure { FeatureAdapter.LIVE_SC.failure("打开面板", it) }
    }

    fun changed(number: Long) {
        if (number != room) return
        panel?.refresh()
        badge()
    }

    private fun badge() {
        val unread = history.unread(room)
        if (button.unread == unread) return
        button.unread = unread
        button.contentDescription = if (unread == 0) title else "$title ($unread)"
        button.invalidate()
    }

    override fun onGlobalLayout() {
        try {
            place()
        } catch (error: Exception) {
            close()
            FeatureAdapter.LIVE_SC.failure("入口布局", error)
            HookRuntime.log("LIVE_SC_LAYOUT_UNSUPPORTED: ${error.javaClass.simpleName}")
        }
    }

    private fun place() {
        val pager = root.findViewById<ViewGroup>(pagerId)
        val recycler = pager?.children?.filterIsInstance<ViewGroup>()?.singleOrNull()
        val page = recycler?.children?.filterIsInstance<FrameLayout>()?.singleOrNull {
            it.getGlobalVisibleRect(bounds) && bounds.height() > pager.height / 2
        }
        val player = page?.findViewById<View>(playerId)
        val number = if (player != null) playerRoom(player) else 0L
        val wide = root.width > root.height
        if (room != number || wide != landscape || page !== currentPage) {
            dismissPanel()
            room = number
            landscape = wide
            currentPage = page
            badge()
        }
        if (number > 0 && !attached) {
            LiveRankEntries.attach(activity, button, medal = false)
            attached = true
        } else if (number <= 0 && attached) {
            LiveRankEntries.detach(activity, button)
            attached = false
        }
    }

    fun dismissPanel() {
        panel?.dismiss()
    }

    fun close() {
        (if (observer.isAlive) observer else root.viewTreeObserver).removeOnGlobalLayoutListener(this)
        dismissPanel()
        LiveRankEntries.detach(activity, button)
        attached = false
        currentPage = null
    }
}
