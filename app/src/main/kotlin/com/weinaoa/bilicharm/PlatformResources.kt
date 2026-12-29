// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Resources
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.WindowInsets

// Story opens a translucent subclass of the regular live room during the player transition.
internal fun Class<*>.isLiveRoomActivity(): Boolean =
    generateSequence<Class<*>>(this) { it.superclass }
        .any { it.name == "com.bilibili.bililive.room.ui.roomv3.LiveRoomActivityV3" }

// A screen-off stop can keep the same live player surface. Releasing its insets
// would enqueue a second, unshifted Chronos geometry while the host is asleep.
internal fun Activity.retainLiveLayoutOnStop(): Boolean =
    javaClass.isLiveRoomActivity() && acceptsPortraitInsets() && !isChangingConfigurations &&
        (getSystemService(android.os.PowerManager::class.java)?.isInteractive == false ||
            getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true)

/** Resource IDs in the injected host and platform are resolved against the installed APKs. */
@SuppressLint("DiscouragedApi")
internal fun Resources.externalIdentifier(name: String, type: String, packageName: String): Int =
    getIdentifier(name, type, packageName)

/** Status bar only. A cutout or the host's own toolbar may require separate space. */
@Suppress("DEPRECATION")
internal fun Activity.systemStatusBarTop(): Int? {
    val attached = window.peekDecorView()?.rootWindowInsets
    return if (Build.VERSION.SDK_INT >= 30) {
        val insets = attached ?: windowManager.currentWindowMetrics.windowInsets
        insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    } else {
        attached?.stableInsetTop
    }
}

// Read from the window before any content-level inset projection.
@Suppress("DEPRECATION")
internal fun Window.visibleStatusTop(insets: WindowInsets): Int {
    if (Build.VERSION.SDK_INT >= 30) return insets.getInsets(WindowInsets.Type.statusBars()).top
    val hidden = attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0 ||
        decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0
    return if (hidden) 0 else insets.systemWindowInsetTop
}

internal fun Window.fullWidthSafeTop(insets: WindowInsets): Int {
    val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetTop ?: 0 else 0
    return maxOf(visibleStatusTop(insets), cutout)
}
