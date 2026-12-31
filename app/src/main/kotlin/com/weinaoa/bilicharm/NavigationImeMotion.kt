// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.WindowManager.LayoutParams
import android.widget.EditText

private fun videoOwner(owner: String) = owner == UNITED_VIDEO || owner == UNITED_PLAYLIST || owner == STORY_ACTIVITY

internal fun videoDialogResizesForIme(owner: String, height: Int, softInputMode: Int): Boolean =
    videoOwner(owner) && height == LayoutParams.MATCH_PARENT &&
        softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST == LayoutParams.SOFT_INPUT_ADJUST_RESIZE

internal fun videoEditorWindow(owner: String, width: Int, height: Int, gravity: Int, mode: Int): Boolean =
    videoOwner(owner) && width == LayoutParams.MATCH_PARENT && height == LayoutParams.MATCH_PARENT &&
        gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM &&
        when (mode and LayoutParams.SOFT_INPUT_MASK_ADJUST) {
            LayoutParams.SOFT_INPUT_ADJUST_RESIZE, LayoutParams.SOFT_INPUT_ADJUST_NOTHING -> true
            else -> false
        }

/** The editor owns a separate window, including the host's dim/blur layer. */
internal class VideoEditorStatus(private val window: Window) {
    private val decor = window.decorView
    private val layout = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    private val originalLayout = decor.systemUiVisibility and layout
    private val draw = LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
    private val flags = window.attributes.flags
    private val color = window.statusBarColor
    private val contrast = Build.VERSION.SDK_INT >= 29 && window.isStatusBarContrastEnforced
    private val modern = if (Build.VERSION.SDK_INT >= 30) ImmersiveStatusBarHook.StatusInsetsLayout(window) else null

    fun apply() {
        if (window.attributes.flags and draw == 0) window.setFlags(draw, draw)
        if (decor.systemUiVisibility and layout == 0) decor.systemUiVisibility = decor.systemUiVisibility or layout
        if (window.statusBarColor != Color.TRANSPARENT) window.statusBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29 && window.isStatusBarContrastEnforced) window.isStatusBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) modern?.extend(window, nativeNavigation = false)
    }

    fun restore() {
        window.setFlags(flags, draw)
        decor.systemUiVisibility = (decor.systemUiVisibility and layout.inv()) or originalLayout
        window.statusBarColor = color
        if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = contrast
        if (Build.VERSION.SDK_INT >= 30) modern?.restore(window)
    }
}

internal fun composeCommentEditorWindow(owner: String, width: Int, height: Int, gravity: Int, mode: Int): Boolean =
    owner == COMPOSE_VERTEX && width == LayoutParams.MATCH_PARENT && height == LayoutParams.MATCH_PARENT &&
        gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM &&
        mode and LayoutParams.SOFT_INPUT_MASK_ADJUST == LayoutParams.SOFT_INPUT_ADJUST_RESIZE

// A cold deep link can compose the toolbar before the Opus hook finishes installing.
internal fun Activity.isOpusDetail(): Boolean {
    val route = intent?.data ?: intent?.getStringExtra("blrouter.pureurl")?.let(Uri::parse) ?: return false
    return isOpusDetailRoute(route.scheme, route.host, route.path)
}

internal fun isOpusDetailRoute(scheme: String?, host: String?, path: String?): Boolean {
    if (scheme != "bilibili" || path == null) return false
    val matches = when (path.substringBeforeLast('/')) {
        "/detail" -> host == "following" || host == "opus"
        "/cmp/detail" -> host == "opus"
        else -> false
    }
    return matches && (path.substringAfterLast('/').toLongOrNull() ?: 0L) > 0L
}

internal fun supportsContinuousKeyboard(activity: Activity): Boolean {
    if (Build.VERSION.SDK_INT < 30) return false
    return when (activity.javaClass.name) {
        UNITED_VIDEO, UNITED_PLAYLIST -> ComposeCommentHook.installed
        else -> false
    }
}

/** Observe dispatch from a child so that the host retains all of its window callbacks. */
@androidx.annotation.RequiresApi(30)
internal class NavigationImeMotion private constructor(
    private val anchor: View,
    private val onSettled: () -> Unit,
) : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
    private val pending = ArrayList<WindowInsetsAnimation>()
    private var transitionBottom: Int? = null
    private val settle = Runnable(onSettled)
    private val imeType = WindowInsets.Type.ime()

    val inProgress: Boolean get() = pending.isNotEmpty()

    override fun onPrepare(animation: WindowInsetsAnimation) {
        if (animation.typeMask and imeType == 0 || pending.any { it === animation }) return
        anchor.removeCallbacks(settle)
        if (!inProgress) transitionBottom = anchor.rootWindowInsets?.getInsets(imeType)?.bottom
        pending += animation
    }

    override fun onProgress(
        insets: WindowInsets,
        runningAnimations: MutableList<WindowInsetsAnimation>,
    ): WindowInsets {
        if (inProgress) transitionBottom = insets.getInsets(imeType).bottom
        return insets
    }

    override fun onEnd(animation: WindowInsetsAnimation) {
        val index = pending.indexOfFirst { it === animation }
        if (index == -1) return
        pending.removeAt(index)
        if (!inProgress) {
            transitionBottom = null
            anchor.post(settle)
        }
    }

    fun coveredBottom(insets: WindowInsets?): Int =
        transitionBottom ?: insets?.getInsets(imeType)?.bottom ?: 0

    fun reset() {
        pending.clear()
        transitionBottom = null
        anchor.removeCallbacks(settle)
    }

    fun close() {
        reset()
        anchor.setWindowInsetsAnimationCallback(null)
        // A dialog can dismiss from Animation.onAnimationEnd while DecorView is
        // still traversing its children. Do not change the child array mid-frame.
        // View.post may never run on a detached dialog, so use the main queue.
        val parent = anchor.parent as? ViewGroup ?: return
        Handler(Looper.getMainLooper()).post {
            if (anchor.parent === parent) parent.removeView(anchor)
        }
    }

    companion object {
        fun attach(parent: ViewGroup, onSettled: () -> Unit): NavigationImeMotion {
            val anchor = View(parent.context)
            anchor.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val motion = NavigationImeMotion(anchor, onSettled)
            anchor.setWindowInsetsAnimationCallback(motion)
            parent.addView(anchor, 0, 0)
            return motion
        }
    }
}

internal fun isHomeCategoryRoute(url: String?): Boolean =
    url?.substringBefore('?') == "bilibili://main/top_category"

internal fun hasReplyEditor(root: View, id: Int): Boolean {
    if (id <= 0) return false
    val input = root.findViewById<View>(id) ?: return false
    val queue = ArrayDeque<View>()
    queue.addLast(input)
    while (queue.isNotEmpty()) {
        when (val view = queue.removeFirst()) {
            is EditText -> return true
            is ViewGroup -> repeat(view.childCount) { queue.addLast(view.getChildAt(it)) }
        }
    }
    return false
}

/** The host can replace its padding while a window remains open. */
internal class NativeStatusPadding {
    private var target: View? = null
    private var initial = 0
    private var written: Int? = null
    private val location = IntArray(2)

    fun fit(view: View, windowTopInset: Int): Boolean {
        val moved = if (target !== view) release() else false
        if (target == null || view.paddingTop != written) initial = view.paddingTop
        target = view
        view.getLocationInWindow(location)
        val top = maxOf(initial, remainingTopInset(windowTopInset, location[1]))
        written = top
        if (view.paddingTop == top) return moved
        setTop(view, top)
        return true
    }

    fun release(): Boolean {
        val view = target
        val current = written
        target = null
        written = null
        if (view == null || view.paddingTop != current || current == initial) return false
        setTop(view, initial)
        return true
    }

    private fun setTop(view: View, top: Int) {
        view.setPadding(view.paddingLeft, top, view.paddingRight, view.paddingBottom)
    }
}
