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
            // Vertex shares its Activity with Opus and passes the original URI as an extra.
            if (name == COMPOSE_VERTEX || name == "kntr.common.compose.launcher.ComposeContainerActivity") {
                val target = route ?: intent?.getStringExtra("blrouter.pureurl")?.let(Uri::parse)
                return if (target != null && isMessageRoute(target.scheme, target.host, target.path)) Compose else null
            }
            return when {
                name == "com.bilibili.lib.ui.ComposeActivity" &&
                    intent?.getStringExtra("fragment") == "com.bilibili.bplus.privateletter.notification.ui.NotificationPageFragment" -> Compose
                name.startsWith("com.bilibili.bplus.im.") || name.startsWith("com.bilibili.app.im.") -> Page
                name == "tv.danmaku.bili.ui.webview.MWebActivity" &&
                    (route.isMessageWebPage() || intent?.getStringExtra("url")?.let(Uri::parse).isMessageWebPage()) -> Page
                else -> null
            }
        }

        internal fun isMessageRoute(scheme: String?, host: String?, path: String?): Boolean {
            if (scheme != "bilibili") return false
            return host == "im" || host == "link" && (
                path == "/im_home" || path == "/compose/im_home" ||
                    path?.startsWith("/im_sessions/") == true || path?.startsWith("/compose/im_sessions/") == true
            )
        }

        private fun Uri?.isMessageWebPage(): Boolean =
            this?.scheme == "https" && host == "message.bilibili.com"
    }
}
