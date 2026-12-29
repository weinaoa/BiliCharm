// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView

/** Resolve resources in the installed host, never by the module's own R values. */
internal class BackToTopPages(private val host: Activity, private val root: View) {
    private fun id(name: String) = host.resources.externalIdentifier(name, "id", host.packageName)
    private val mine = id("mine_recycle")
    private val live = host.javaClass.name == "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3"
    private val messages = if (live) id("danmaku_list_area") else 0
    private val interaction = if (live) id("interaction_container") else 0
    private val chatList = if (live) id("recycler_v2") else 0
    private val home = HostHome.matches(host)
    private val navigation = if (home) id("bottom_navigation") else 0
    private val label = if (home) id("tab_text") else 0
    private var mineTab: TextView? = null

    private fun findMine(view: View): TextView? {
        if (view.id == label && view is TextView && BottomBarPolicy.key(view.text.toString()) == "mine") return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findMine(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    fun onMine(): Boolean {
        if (navigation == 0 || label == 0) return false
        if (mineTab?.isAttachedToWindow != true) {
            mineTab = root.findViewById<View>(navigation)?.let(::findMine)
        }
        return mineTab?.isSelected == true
    }

    fun excluded(view: View): Boolean {
        var node: View? = view
        var inChatList = false
        while (node != null) {
            val key = node.id
            if (key > 0) {
                if (key == mine || key == messages) return true
                if (key == chatList) inChatList = true
                if (key == interaction && inChatList) return true
            }
            node = node.parent as? View
        }
        return false
    }

    private val video = host.javaClass.name == UNITED_VIDEO || host.javaClass.name == UNITED_PLAYLIST
    private val intro = if (video) id("fl_intro_container") else 0
    private val recycler = if (video) id("recycler") else 0
    private val button = if (video) id("button") else 0
    private val icon = if (video) id("icon") else 0
    private val text = if (video) id("text") else 0
    private var source: View? = null
    private var container: ViewGroup? = null
    private class NativeButton(val tap: ImageView, arrow: ImageView, val title: TextView) {
        val parts = listOf(tap, arrow, title)
    }
    private var hidden: NativeButton? = null
    private var warned = false

    /** Only take ownership after the module has successfully shown its own button. */
    fun onShown(view: View) {
        if (intro == 0 || recycler == 0 || view.id != recycler || source === view) return
        val parent = view.parent as? ViewGroup ?: return
        // Other tabs and items in a playlist can keep an inactive intro attached.
        val slot = (0 until parent.childCount).singleOrNull { parent.getChildAt(it).id == intro } ?: return
        val area = parent.getChildAt(slot) as? ViewGroup ?: return
        release()
        source = view
        container = area
    }

    private fun knownTitle(title: TextView) = when (title.text.toString()) {
        "顶部", "刚在看", "頂部", "剛在看" -> true
        else -> {
            if (!warned) HookRuntime.log("BACK_TO_TOP_NATIVE_UNRECOGNIZED")
            warned = true
            false
        }
    }

    fun sync() {
        val area = container ?: return
        if (!area.isAttachedToWindow || source?.isAttachedToWindow != true || area.parent !== source?.parent) {
            release()
            return
        }
        hidden?.let { control ->
            val panel = control.tap.parent as? ViewGroup
            if (panel?.childCount == 3 && panel.parent?.parent === area &&
                control.parts.all { it.isAttachedToWindow && it.parent === panel } && knownTitle(control.title)) {
                for (child in control.parts) if (child.visibility == View.VISIBLE) child.visibility = View.INVISIBLE
                return
            }
            restore()
        }
        if (!area.isShown || area.childCount != 1) return
        val wrapper = area.getChildAt(0) as? ViewGroup ?: return
        if (wrapper.childCount != 1) return
        val panel = wrapper.getChildAt(0) as? ViewGroup ?: return
        if (!panel.isShown || panel.childCount != 3) return
        val tap = panel.findViewById<View>(button) as? ImageView ?: return
        val arrow = panel.findViewById<View>(icon) as? ImageView ?: return
        val title = panel.findViewById<View>(text) as? TextView ?: return
        val control = NativeButton(tap, arrow, title)
        if (control.parts.any { it.parent !== panel || !it.isShown } || !tap.isClickable) return
        if (!knownTitle(title)) return
        // Leave the host's state/visibility on the enclosing float layer alone.
        hidden = control
        for (child in control.parts) child.visibility = View.INVISIBLE
    }

    private fun restore() {
        val control = hidden ?: return
        for (child in control.parts) if (child.visibility == View.INVISIBLE) child.visibility = View.VISIBLE
        hidden = null
    }

    fun release() {
        restore()
        source = null
        container = null
    }
}
