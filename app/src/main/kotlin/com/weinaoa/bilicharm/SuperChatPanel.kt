// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.isVisible
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class SuperChatPanel(
    private val activity: Activity, private val history: SuperChatHistory, private val room: Long,
    private val language: String, private val wide: Boolean
) {
    private val dialog = Dialog(activity, android.R.style.Theme_Material_Dialog_NoActionBar)
    private var confirm: AlertDialog? = null
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    private var items = emptyList<SuperChat>()
    private fun tr(s: String) = SettingsText.text(s, language)
    private fun dp(n: Int) = (n * activity.resources.displayMetrics.density).toInt()
    private fun background(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float, color: Int = Color.WHITE) = TextView(activity).apply {
        text = value
        textSize = size
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(color)
        includeFontPadding = false
    }
    private val muted = 0xffb9b8c6.toInt()
    private val title = label(tr("SC 面板"), 18f).apply { setTypeface(null, Typeface.BOLD) }
    private val clear = label(tr("清空"), 14f, muted)
    private val latest = label(tr("回到最新"), 13f, 0xffffcd79.toInt())
    private val list = ListView(activity)
    private val empty = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(20), 0, dp(20), dp(26))
        addView(label("SC", 18f, 0xffffd486.toInt()).apply {
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            background = background(0xff393440.toInt(), 16)
        }, dp(62), dp(46))
        addView(label(tr("还没有醒目留言"), 16f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(8))
        })
        addView(label(tr("本房间收到的 SC 会留在这里，展示结束后也能回看"), 13f, muted).apply {
            gravity = Gravity.CENTER
        })
    }
    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        // ListView may query the old selection while processing a removal.
        override fun getItemId(position: Int) = items.getOrNull(position)?.id ?: ListView.INVALID_ROW_ID
        override fun hasStableIds() = true
        override fun isEnabled(position: Int) = false
        override fun areAllItemsEnabled() = false
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            ((convertView as? Card) ?: Card()).apply { bind(getItem(position)) }
    }

    // The host view loads through the same image pipeline and cache as native live chat.
    private val imageConstructor = runCatching {
        activity.classLoader.loadClass("com.bilibili.lib.image2.view.BiliImageView")
            .asSubclass(ImageView::class.java).also {
                require(it.getMethod("setImageURI", android.net.Uri::class.java).declaringClass == it)
            }.getConstructor(Context::class.java)
    }.getOrNull()
    private val amount = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US)

    private inner class Avatar : FrameLayout(activity) {
        private val initial = label("", 16f).apply {
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
        }
        private val portrait = FrameLayout(activity).apply {
            clipToOutline = true
            addView(initial, -1, -1)
        }
        private val rank = label("", 9f).apply {
            gravity = Gravity.CENTER
            setPadding(dp(3), 0, dp(3), 0)
            setSingleLine()
        }
        private var url: String? = null

        init {
            addView(portrait, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
            addView(rank, FrameLayout.LayoutParams(-2, dp(13), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        }

        fun bind(item: SuperChat, colors: SuperChatTier.Colors) {
            initial.text = if (item.sender.isBlank()) "?" else item.sender.take(Character.charCount(item.sender.codePointAt(0)))
            val role = when (item.guard) {
                1 -> "总督" to 0xffc73b4e.toInt()
                2 -> "提督" to 0xff884abd.toInt()
                3 -> "舰长" to 0xff2277bd.toInt()
                else -> null
            }
            initial.setTextColor(0xff1a1b1e.toInt())
            background = role?.let { background(it.second, 24) }
            portrait.background = background(colors.header, 24)
            initial.setBackgroundColor(0x261a1b1e)
            rank.isVisible = role != null
            if (role != null) {
                rank.text = tr(role.first)
                rank.background = background(role.second, 5)
            }
            if (item.face == url) return
            // Detach the previous request before recycling a row, including for anonymous SCs.
            if (portrait.childCount > 1) portrait.removeViewAt(1)
            url = item.face
            val link = item.face ?: return
            runCatching {
                val image = imageConstructor?.newInstance(activity) ?: return
                image.setImageURI(link.toUri())
                portrait.addView(image, -1, -1)
            }.onFailure { HookRuntime.log("LIVE_SC_AVATAR_UNSUPPORTED: ${it.javaClass.simpleName}") }
        }
    }

    private inner class Card : LinearLayout(activity) {
        private val avatar = Avatar()
        private val ink = 0xff1a1b1e.toInt()
        private val price = label("", 16f, ink)
        private val medal = label("", 11f).apply {
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(88)
            setPadding(dp(5), 0, dp(5), 0)
            gravity = Gravity.CENTER
        }
        private val sender = label("", 16f, ink).apply {
            setTypeface(null, Typeface.BOLD)
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, dp(5), 0)
        }
        private val stamp = label("", 11f, 0xc01a1b1e.toInt())
        private val message = label("", 16f).apply {
            setPadding(dp(9), dp(7), dp(9), dp(8))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        private val header = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(5), dp(9), dp(4))
            addView(avatar, dp(40), dp(40))
            addView(LinearLayout(activity).apply {
                orientation = VERTICAL
                setPadding(dp(6), 0, 0, 0)
                addView(LinearLayout(activity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(medal, LayoutParams(-2, -2).apply { marginEnd = dp(4) })
                    addView(sender, LayoutParams(0, -2, 1f))
                }, -1, -2)
                addView(LinearLayout(activity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(price, LayoutParams(0, -2, 1f))
                    addView(stamp)
                }, -1, -2)
            }, LayoutParams(0, -2, 1f))
        }
        init {
            orientation = VERTICAL
            background = background(Color.WHITE, 6)
            clipToOutline = true
            addView(header, -1, -2)
            addView(message, -1, -2)
        }
        fun bind(item: SuperChat) {
            val now = System.currentTimeMillis() / 1000
            val colors = item.colorsAt(now)
            header.setBackgroundColor(colors.header)
            message.setBackgroundColor(colors.body)
            message.setTextColor(colors.text)
            avatar.bind(item, colors)
            medal.isVisible = item.medal != null
            item.medal?.let { badge ->
                medal.text = buildSpannedString {
                    append(badge.name)
                    bold { append(" ").append(badge.level.toString()) }
                }
                medal.setTextColor(badge.text)
                medal.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(badge.start, badge.end)).apply { cornerRadius = dp(12).toFloat() }
            }
            price.text = buildSpannedString {
                append("CN¥")
                bold { append(amount.format(item.price)) }
            }
            sender.text = item.sender.ifBlank { tr("匿名观众") }
            val active = item.activeAt(now)
            val clock = time.format(Instant.ofEpochSecond(item.sent))
            stamp.gravity = Gravity.END
            stamp.text = if (active) "${tr("展示中")} · $clock" else clock
            message.text = item.translation?.let { "${item.message}\n🌐 $it" } ?: item.message
        }
    }

    private val expiry = Runnable { refresh() }

    fun refresh() {
        val browsing = list.canScrollVertically(-1)
        val top = list.getChildAt(0)?.top ?: 0
        val first = items.getOrNull(list.firstVisiblePosition)?.id
        items = history.list(room)
        val heading = tr("SC 面板")
        title.text = if (items.isEmpty()) heading else "$heading  ·  ${items.size}"
        empty.isVisible = items.isEmpty()
        clear.isVisible = items.isNotEmpty()
        list.isVisible = items.isNotEmpty()
        adapter.notifyDataSetChanged()
        list.removeCallbacks(expiry)
        if (items.isEmpty()) {
            latest.isVisible = false
            return
        }
        if (browsing && first != null) {
            val index = items.indexOfFirst { it.id == first }
            if (index >= 0) list.setSelectionFromTop(index, top)
        } else {
            history.read(room)
            list.setSelection(0)
        }
        latest.isVisible = browsing
        val now = System.currentTimeMillis()
        items.asSequence().map { it.expires * 1000 - now }.filter { it > 0 }.minOrNull()?.let {
            list.postDelayed(expiry, it + 50)
        }
    }

    fun show(onDismiss: () -> Unit) {
        val header = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, -1, 1f))
            addView(latest, -2, -1)
            addView(clear.apply { gravity = Gravity.CENTER }, dp(54), -1)
            addView(label("×", 24f).apply {
                contentDescription = tr("关闭")
                gravity = Gravity.CENTER
                setOnClickListener { dismiss() }
            }, dp(42), -1)
        }
        clear.setOnClickListener {
            confirm = AlertDialog.Builder(activity).setMessage(tr("清空本房间的 SC 记录？"))
                .setNegativeButton(tr("取消"), null)
                .setPositiveButton(tr("清空")) { _, _ -> history.clear(room); refresh() }.show()
        }
        latest.setOnClickListener {
            if (items.isNotEmpty()) list.setSelection(0)
            history.read(room)
            latest.isVisible = false
        }
        list.adapter = adapter
        list.divider = Color.TRANSPARENT.toDrawable()
        list.dividerHeight = dp(4)
        list.isVerticalScrollBarEnabled = false
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: android.widget.AbsListView, state: Int) = Unit
            override fun onScroll(view: android.widget.AbsListView, start: Int, count: Int, total: Int) {
                latest.isVisible = items.isNotEmpty() && list.canScrollVertically(-1)
                if (!latest.isVisible && count > 0) history.read(room)
            }
        })
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = background(0xff1b1b25.toInt(), 24)
            setPadding(dp(14), 0, dp(14), dp(16))
            addView(header, -1, dp(60))
            addView(empty, -1, -1)
            addView(list, -1, -1)
        })
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener {
            list.removeCallbacks(expiry)
            confirm?.dismiss()
            onDismiss()
        }
        val root = activity.window.decorView
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            setDimAmount(.18f)
            setGravity(if (wide) Gravity.END or Gravity.CENTER_VERTICAL else Gravity.BOTTOM)
            attributes = attributes.apply {
                if (wide) x = dp(12) else y = dp(10)
                width = minOf(root.width - dp(20), dp(if (wide) 354 else 500))
                height = if (wide) root.height - dp(48) else (root.height * .48f).toInt()
            }
        }
        dialog.show()
        refresh()
    }

    fun dismiss() = dialog.dismiss()
}
