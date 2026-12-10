/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.net.Uri

internal enum class MessageNavigationInsets {
    Compose, Page;

    companion object {
        fun forActivity(activity: Activity): MessageNavigationInsets? {
            val name = activity.javaClass.name
            val intent = activity.intent
            val route = intent?.data
            return when {
                name == "kntr.common.compose.launcher.ComposeContainerActivity" && route.isMessageRoute() -> Compose
                name == "com.bilibili.lib.ui.ComposeActivity" &&
                    intent?.getStringExtra("fragment") == "com.bilibili.bplus.privateletter.notification.ui.NotificationPageFragment" -> Compose
                name.startsWith("com.bilibili.bplus.im.") || name.startsWith("com.bilibili.app.im.") -> Page
                name == "tv.danmaku.bili.ui.webview.MWebActivity" &&
                    (route.isMessageWebPage() || intent?.getStringExtra("url")?.let(Uri::parse).isMessageWebPage()) -> Page
                else -> null
            }
        }

        private fun Uri?.isMessageRoute(): Boolean {
            if (this?.scheme != "bilibili") return false
            return host == "im" || host == "link" && (
                path == "/compose/im_home" || path?.startsWith("/compose/im_sessions/") == true
            )
        }

        private fun Uri?.isMessageWebPage(): Boolean =
            this?.scheme == "https" && host == "message.bilibili.com"
    }
}
