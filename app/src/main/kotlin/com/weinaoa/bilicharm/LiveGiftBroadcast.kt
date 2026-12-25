// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** The scrolling notice view also carries system messages and local room events. */
internal class LiveGiftBroadcast(view: Class<*>) {
    init {
        require(view.name == "com.bilibili.bililive.room.ui.roomv3.notice.widget.FullScreenNoticeView")
    }

    private val notice = view.getMethod("getNoticeMsg")
    private val type = notice.returnType.also {
        require(it.name == "com.bilibili.bililive.videoliveplayer.net.beans.gateway.userinfo.LiveNotice")
    }
    private val gift = type.getMethod("isGift").also { require(it.returnType == Boolean::class.javaPrimitiveType) }
    private val local = type.getMethod("isSelfRoom").also { require(it.returnType == Boolean::class.javaPrimitiveType) }

    fun matches(view: Any): Boolean {
        val message = notice.invoke(view) ?: return false
        return gift.invoke(message) == true && local.invoke(message) == false
    }
}
