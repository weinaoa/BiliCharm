/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.*
import android.widget.ImageView
import java.util.WeakHashMap

/**

 * Keep tab controls safe and preserve the finite My page end position.

 */
class MainNavigationInsets(private val activity: Activity) {
    private var tabs: NativeTabs? = null
    private val bottomAvoidance = MainBottomAvoidance()
    private val touchInset = NavigationTouchSafety.Reservation()
    private var content: View? = null
    private val profileTail = ProfileTail(activity)

    fun bind(content: View): Boolean {
        this.content = content
        if (!HostHome.matches(activity)) return false
        val navigation = content.hostChild("bottom_navigation") as? ViewGroup ?: return false
        if (navigation.javaClass.name != "com.bilibili.lib.homepage.widget.TabHost") return false
        val controls = navigation.hostChild("container") as? ViewGroup ?: return false
        val artwork = navigation.hostChild("tab_background") ?: return false
        if (artwork.layoutParams !is ViewGroup.MarginLayoutParams) return false
        if (tabs?.matches(navigation, controls, artwork) != true) {
            restore()
            tabs = NativeTabs(navigation, controls, artwork)
        }
        return true
    }

    fun apply(inset: Int, floatingMine: Boolean = false): Boolean {
        val tabs = tabs ?: return false
        val content = content ?: return false
        if (!tabs.controls.isLaidOut || tabs.controls.height <= 0) return false
        var changed = tabs.place(inset)
        changed = bottomAvoidance.apply(tabs.bar, content, activity.window.decorView.height, inset) || changed
        touchInset.place(tabs.bar, if (floatingMine) 0 else inset)
        val profileChanged = profileTail.synchronize(content, inset.takeUnless { floatingMine })
        return changed || profileChanged
    }

    private fun View.hostChild(name: String): View? {
        val id = resources.externalIdentifier(name, "id", activity.packageName)
        return if (id > 0) findViewById(id) else null
    }

    private data class Layout(
        val barHeight: Int,
        val controlHeight: Int,
        val controlBottom: Int,
        val artHeight: Int,
        val artMargin: Int,
    )

    private class NativeTabs(val bar: ViewGroup, val controls: ViewGroup, private val image: View) {
        private val artwork get() = image.layoutParams as? ViewGroup.MarginLayoutParams
        private var saved: Layout? = null
        private var written: Layout? = null
        private var owned = false
        private var clip = bar.clipToPadding
        private var scale = (image as? ImageView)?.scaleType
        private var artworkMeasured = 0
        private var controlsMeasured = 0

        fun matches(bar: View, controls: View, artwork: View): Boolean =
            this.bar === bar && this.controls === controls && image === artwork

        private fun read(params: ViewGroup.MarginLayoutParams): Layout = Layout(
            bar.layoutParams.height, controls.layoutParams.height, controls.paddingBottom,
            params.height, params.bottomMargin,
        )

        fun place(inset: Int): Boolean {
            val params = artwork ?: return false
            val native = read(params)
            val last = written
            val original = saved
            val baseline = if (last == null || original == null) native else Layout(
                baseline(native.barHeight, last.barHeight, original.barHeight),
                baseline(native.controlHeight, last.controlHeight, original.controlHeight),
                baseline(native.controlBottom, last.controlBottom, original.controlBottom),
                baseline(native.artHeight, last.artHeight, original.artHeight),
                baseline(native.artMargin, last.artMargin, original.artMargin),
            )

            if (last == null || !owned) {
                if (last == null || controls.height != last.controlHeight) controlsMeasured = controls.height
                if (last == null || image.height != last.artHeight) artworkMeasured = image.height
                (image as? ImageView)?.scaleType?.let {
                    if (last == null || it != ImageView.ScaleType.FIT_XY) scale = it
                }
                if (last == null || bar.clipToPadding) clip = bar.clipToPadding
            } else if (native.artHeight != last.artHeight) {
                artworkMeasured = image.height
            }

            val controlsBase = baseline.controlHeight.takeIf { it > 0 } ?: controlsMeasured
            val desired = Layout(
                baseline.barHeight.let { if (it > 0) it + inset else it },
                controlsBase + inset,
                baseline.controlBottom + inset,
                MainBottomGeometry.backgroundHeight(baseline.artHeight, artworkMeasured, inset),
                baseline.artMargin - MainBottomGeometry.consume(inset, baseline.artMargin),
            )
            saved = baseline
            written = desired
            owned = true
            bar.clipToPadding = false
            (image as? ImageView)?.let { if (it.scaleType != ImageView.ScaleType.FIT_XY) it.scaleType = ImageView.ScaleType.FIT_XY }
            return write(native, desired)
        }

        fun release() {
            if (!owned) return
            owned = false
            val original = saved ?: return
            val last = written ?: return
            val params = artwork
            if (params != null) {
                val current = read(params)
                write(current, Layout(
                    baseline(current.barHeight, last.barHeight, original.barHeight),
                    baseline(current.controlHeight, last.controlHeight, original.controlHeight),
                    baseline(current.controlBottom, last.controlBottom, original.controlBottom),
                    baseline(current.artHeight, last.artHeight, original.artHeight),
                    baseline(current.artMargin, last.artMargin, original.artMargin),
                ))
            } else {
                setHeight(bar, baseline(bar.layoutParams.height, last.barHeight, original.barHeight))
                setHeight(controls, baseline(controls.layoutParams.height, last.controlHeight, original.controlHeight))
                if (controls.paddingBottom == last.controlBottom) setControlBottom(original.controlBottom)
            }
            if (!bar.clipToPadding) bar.clipToPadding = clip
            (image as? ImageView)?.let { if (it.scaleType == ImageView.ScaleType.FIT_XY && scale != null) it.scaleType = scale }
        }

        private fun write(current: Layout, target: Layout): Boolean {
            if (current == target) return false
            setHeight(bar, target.barHeight)
            setHeight(controls, target.controlHeight)
            if (current.controlBottom != target.controlBottom) setControlBottom(target.controlBottom)
            if (current.artHeight != target.artHeight || current.artMargin != target.artMargin) {
                val params = artwork ?: return true
                params.height = target.artHeight
                params.bottomMargin = target.artMargin
                image.layoutParams = params
            }
            return true
        }

        private fun setHeight(view: View, height: Int) {
            val params = view.layoutParams
            if (params.height == height) return
            params.height = height
            view.layoutParams = params
        }

        private fun setControlBottom(bottom: Int) {
            controls.setPadding(controls.paddingLeft, controls.paddingTop, controls.paddingRight, bottom)
        }

        private fun baseline(current: Int, last: Int, original: Int): Int =
            if (current == last) original else current
    }

    private class ProfileTail(private val activity: Activity) {
        private inner class Binding(val list: ViewGroup) {
            private val insetState = paddingByList.getOrPut(list, ::BottomSheetInsetState)
            private val initialClip = list.clipToPadding

            fun reserve(pixels: Int): Boolean {
                val clipped = list.clipToPadding
                if (clipped) list.clipToPadding = false
                return setBottom(insetState.apply(list.paddingBottom, pixels)) || clipped
            }

            fun release(): Boolean {
                val changed = setBottom(insetState.restore(list.paddingBottom))
                val clipped = initialClip && !list.clipToPadding
                if (clipped) list.clipToPadding = true
                return changed || clipped
            }

            private fun setBottom(value: Int): Boolean {
                if (value == list.paddingBottom) return false
                list.setPaddingRelative(list.paddingStart, list.paddingTop, list.paddingEnd, value)
                return true
            }
        }

        private val listId = activity.resources.externalIdentifier("mine_recycle", "id", activity.packageName)
        private val paddingByList = WeakHashMap<ViewGroup, BottomSheetInsetState>()
        private val location = IntArray(2)
        private var active: Binding? = null

        fun synchronize(root: View, systemInset: Int?): Boolean {
            if (systemInset == null) return detach()
            val candidate = locate(root)
            val replaced = active?.list !== candidate
            val released = if (replaced) detach() else false
            if (candidate == null) return released
            val binding = active ?: Binding(candidate).also { active = it }
            val viewportBottom = screenEnd(candidate)
            val windowBottom = screenEnd(activity.window.decorView)
            return binding.reserve(MainContentSafeArea.extra(viewportBottom, windowBottom, systemInset)) || released
        }

        fun detach(): Boolean {
            val former = active
            active = null
            return former?.release() == true
        }

        private fun locate(root: View): ViewGroup? {
            if (listId <= 0) return null
            val stack = ArrayDeque<View>().apply { add(root) }
            while (stack.isNotEmpty()) {
                val container = stack.removeLast() as? ViewGroup ?: continue
                if (!container.isShown) continue
                if (container.id == listId) return container
                for (index in 0 until container.childCount) stack.addLast(container.getChildAt(index))
            }
            return null
        }

        private fun screenEnd(view: View): Int {
            view.getLocationOnScreen(location)
            return location[1] + view.height
        }
    }

    fun restore() {
        touchInset.release()
        bottomAvoidance.restore()
        profileTail.detach()
        tabs?.release()
    }

}
