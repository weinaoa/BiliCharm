/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import java.util.function.Supplier

/** Projects the configured order onto native views while preserving the host's tab indices. */
internal class CustomBottomBarHook(private val config: Supplier<Config>) {
    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private val bars = mutableMapOf<Activity, NativeBar>()

            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                if (HostHome.matches(activity)) {
                    bars[activity] = NativeBar(activity)
                }
            }

            override fun onActivityDestroyed(activity: Activity) { bars.remove(activity)?.detach() }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })
    }

    private inner class NativeBar(activity: Activity) {
        private val decor = activity.window.decorView
        private val navigationId = activity.resources.externalIdentifier("bottom_navigation", "id", activity.packageName)
        private val containerId = activity.resources.externalIdentifier("container", "id", activity.packageName)
        private val labelId = activity.resources.externalIdentifier("tab_text", "id", activity.packageName)
        private val publishId = activity.resources.externalIdentifier("home_publish_icon", "id", activity.packageName)
        private var container: ViewGroup? = null
        private var knownKeys: List<String?> = emptyList()
        private val changes = mutableMapOf<View, TabPresentation>()
        private val draw = ViewTreeObserver.OnPreDrawListener {
            try {
                project()
            } catch (error: Exception) {
                release()
                DiagnosticLogs.error("NATIVE_BOTTOM_BAR", error)
            }
            true
        }

        init { decor.viewTreeObserver.addOnPreDrawListener(draw) }

        fun detach() {
            decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(draw)
            release()
        }

        private fun readKey(view: View): String? {
            if (view.findViewById<View>(publishId)?.visibility == View.VISIBLE) return "publish"
            val title = (view.findViewById<View>(labelId) as? TextView)?.text?.toString().orEmpty()
            return title.takeIf(String::isNotBlank)?.let(BottomBarPolicy::key)
        }

        private fun project() {
            val next = decor.findViewById<View>(navigationId)?.findViewById<View>(containerId) as? ViewGroup
            if (container !== next) {
                release()
                container = next
                knownKeys = emptyList()
            }
            val track = next ?: return
            val children = List(track.childCount, track::getChildAt)
            val keys = children.map(::readKey)
            if (keys != knownKeys) {
                knownKeys = keys
                val recognized = keys.filterNotNull().filter { it in BottomBarPolicy.KEYS }
                if (recognized.size >= 2) BottomBarPolicy.available = recognized
            }

            val current = config.get()
            if (!current.b("HOME_CUSTOM_BOTTOM_BAR") ||
                (Build.VERSION.SDK_INT >= 33 && current.b("HOME_GLASS_BOTTOM_BAR"))) {
                release()
                return
            }

            val candidates = keys.indices.filter { keys[it] != null }.map(children::get).toSet()
            val stale = changes.keys - candidates
            for (child in stale) changes.remove(child)?.restore()

            val visibleKeys = keys.mapIndexed { index, key ->
                val child = children[index]
                if (key != null && changes.getOrPut(child) { TabPresentation(child) }.nativeVisibility() == View.VISIBLE) key else null
            }
            val ordered = BottomBarPolicy.nativeOrder(visibleKeys, BottomBarPolicy.visible(current, false))
            if (ordered.isEmpty()) {
                release()
                return
            }
            val showing = ordered.map(children::get)
            for (child in candidates - showing.toSet()) changes.getValue(child).hide()

            val space = track.width - track.paddingLeft - track.paddingRight
            if (space <= 0) {
                for (child in showing) changes.getValue(child).restore()
                return
            }
            val rtl = track.layoutDirection == View.LAYOUT_DIRECTION_RTL
            showing.forEachIndexed { index, child ->
                val fromStart = space * index / showing.size
                val toEnd = space * (index + 1) / showing.size
                val left = if (rtl) track.width - track.paddingRight - toEnd else track.paddingLeft + fromStart
                changes.getValue(child).place(left, toEnd - fromStart)
                FeatureProbe.CUSTOM.applied()
            }
        }

        private fun release() {
            changes.values.forEach(TabPresentation::restore)
            changes.clear()
        }
    }

    private class Override<T : Any> {
        private var host: T? = null
        private var applied: T? = null

        fun baseline(actual: T): T {
            if (actual != applied) host = actual
            return host ?: actual
        }

        fun update(actual: T, target: T, write: (T) -> Unit) {
            baseline(actual)
            applied = target
            if (actual != target) write(target)
        }

        fun restore(actual: T, write: (T) -> Unit) {
            val original = baseline(actual)
            if (actual != original) write(original)
            applied = null
        }
    }

    private class TabPresentation(private val tab: View) {
        private val visibility = Override<Int>()
        private val translation = Override<Float>()
        private var width = Override<Int>()
        private var weight = Override<Float>()
        private var trackedParams: ViewGroup.LayoutParams? = null

        fun nativeVisibility() = visibility.baseline(tab.visibility)

        fun hide() {
            restoreGeometry()
            if (nativeVisibility() == View.VISIBLE) visibility.update(tab.visibility, View.GONE) { tab.visibility = it }
            else visibility.restore(tab.visibility) { tab.visibility = it }
        }

        fun place(left: Int, size: Int) {
            visibility.restore(tab.visibility) { tab.visibility = it }
            editSize(size)
            val origin = translation.baseline(tab.translationX)
            translation.update(tab.translationX, origin + left - tab.left) { tab.translationX = it }
        }

        fun restore() {
            visibility.restore(tab.visibility) { tab.visibility = it }
            restoreGeometry()
        }

        private fun restoreGeometry() {
            translation.restore(tab.translationX) { tab.translationX = it }
            editSize(null)
        }

        private fun editSize(size: Int?) {
            val params = tab.layoutParams ?: return
            if (params !== trackedParams) {
                trackedParams = params
                width = Override()
                weight = Override()
            }
            val linear = params as? LinearLayout.LayoutParams
            val beforeWidth = params.width
            val beforeWeight = linear?.weight
            if (size != null) {
                width.update(beforeWidth, size) { params.width = it }
                if (linear != null) weight.update(linear.weight, 0f) { linear.weight = it }
            } else {
                width.restore(beforeWidth) { params.width = it }
                if (linear != null) weight.restore(linear.weight) { linear.weight = it }
            }
            if (params.width != beforeWidth || linear?.weight != beforeWeight) tab.layoutParams = params
        }
    }
}
