// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.children
import androidx.core.view.isVisible

/** Keep the host's player, controls and operation rows in one layout coordinate space. */
internal class LiveRoomStatusLayout(
    private val decor: View,
    private val pageType: Class<out FrameLayout>,
    private val chronosLayout: LiveRoomChronosLayout?,
    private val wallpaper: LiveRoomWallpaper?,
) {
    private val resources = decor.resources
    private val packageName = decor.context.packageName
    private val pagerId = resources.externalIdentifier("rv_room_list", "id", packageName)
    private val foregroundId = resources.externalIdentifier("root_layout", "id", packageName)
    private val coverId = resources.externalIdentifier("cover", "id", packageName)
    private val chronosId = resources.externalIdentifier(LiveRoomChronosLayout.VIEW_ID, "id", packageName)
    private val pages = mutableMapOf<FrameLayout, Page>()
    private val windowLocation = IntArray(2)

    fun available(): Boolean = pagerId != 0 && foregroundId != 0 && attachedPages().any()

    fun place(safeTop: Int, navigationInset: Int): Boolean {
        decor.getLocationInWindow(windowLocation)
        val windowBottom = windowLocation[1] + decor.height
        val attached = attachedPages().toSet()
        val removed = pages.keys.filterNot(attached::contains)
        var changed = false
        for (page in removed) changed = pages.remove(page)!!.restore() || changed
        for (page in attached) {
            changed = pages.getOrPut(page) { Page(page) }
                .place(safeTop, windowBottom, navigationInset) || changed
        }
        return changed
    }

    fun restore() {
        pages.values.forEach { it.restore() }
        pages.clear()
    }

    private fun attachedPages(): Sequence<FrameLayout> {
        val pager = decor.findViewById<ViewGroup>(pagerId) ?: return emptySequence()
        val recycler = pager.children.filterIsInstance<ViewGroup>().singleOrNull { child ->
            generateSequence<Class<*>>(child.javaClass) { it.superclass }
                .any { it.name == "androidx.recyclerview.widget.RecyclerView" }
        } ?: return emptySequence()
        return recycler.children.filter(pageType::isInstance).map(pageType::cast).filter { page ->
            page.children.any { it.id == foregroundId && it is ViewGroup }
        }
    }

    private inner class Page(private val view: FrameLayout) {
        private var nativeTop = view.paddingTop
        private var writtenTop = nativeTop
        private val nativeClip = view.clipToPadding
        private val backdrops = mutableMapOf<View, Margin>()
        private val location = IntArray(2)
        private var chronos: View? = null

        fun place(safeTop: Int, windowBottom: Int, navigationInset: Int): Boolean {
            // A page can slide vertically during RecyclerView paging. All attached pages
            // use the same inset measured at the stationary pager, not their animated Y.
            val pager = (view.parent as? View)?.parent as? View ?: return false
            pager.getLocationInWindow(location)
            val top = remainingTopInset(safeTop, location[1])
            val pagerBottom = location[1] + pager.height
            if (view.paddingTop != writtenTop) nativeTop = view.paddingTop
            writtenTop = maxOf(nativeTop, top)
            val extension = writtenTop - nativeTop
            var changed = setPadding(writtenTop)
            val layers = view.children.filterIsInstance<ImageView>().filter {
                fillsParent(it) && !it.isClickable
            }.toMutableSet<View>()
            // Keep both wallpaper renderers fitted to the native viewport. Paint the extra
            // area from the static cover when its fitted image bounds are available.
            val cover = layers.filterIsInstance<ImageView>().singleOrNull { it.id == coverId }

            val viewport = if (chronosId == 0) null else view.findViewById<FrameLayout>(chronosId)?.takeIf {
                fillsParent(it) && it.parent is FrameLayout
            }
            val height = if (viewport?.isShown == true) decor.height else 0
            val nativeCrop = wallpaper?.bind(view, cover, height) == true
            val layerTop = if (nativeCrop) 0 else extension
            val renderer = viewport?.takeIf { chronosLayout?.manages(it) == true }
            val overlap = (pagerBottom - windowBottom + navigationInset).coerceIn(0, navigationInset)
            // Keep Chronos at the native height even for rooms without a bitmap.
            // Only the outer gradient needs to extend beyond the content at both ends.
            val keepViewport = nativeCrop || (extension > 0 && cover != null && renderer == null)
            if (keepViewport && viewport != null) layers.add(viewport)
            val layerBottom = if (nativeCrop) -overlap else (extension - overlap).coerceAtLeast(0)
            if (chronos !== renderer) chronos?.let { chronosLayout?.place(it, 0) }
            chronos = renderer
            if (renderer != null) {
                layers.add(renderer)
                chronosLayout?.place(renderer, layerTop)
            }
            // Portrait video is a separate, fixed-height sibling of the controls. The
            // host already sizes it to the whole page, including the status strip.
            val video = if (extension > 0) fullPageVideo() else null
            if (video != null) layers.add(video)
            val removed = backdrops.keys.filterNot(layers::contains)
            for (layer in removed) changed = backdrops.remove(layer)!!.restore() || changed
            for (layer in layers) {
                val margin = backdrops.getOrPut(layer) { Margin(layer) }
                changed = when {
                    layer === video -> margin.place(extension, 0)
                    keepViewport && layer === viewport -> margin.place(0, -overlap)
                    else -> margin.place(layerTop, layerBottom)
                } || changed
            }
            val clip = nativeClip && (extension == 0 || layers.isEmpty())
            if (view.clipToPadding != clip) {
                view.clipToPadding = clip
                changed = true
            }
            return changed
        }

        private fun fullPageVideo(): FrameLayout? =
            view.children.filterIsInstance<FrameLayout>().singleOrNull { layer ->
                val layout = layer.layoutParams as? FrameLayout.LayoutParams ?: return@singleOrNull false
                layer.id != foregroundId && layer.isVisible && layer.width == view.width &&
                    layout.height > 0 && (layout.height == view.height || layout.height == decor.height) &&
                    layer.children.any { child ->
                        child.javaClass.name.startsWith("com.bilibili.bililive.playercore.") &&
                            child.width == layer.width && child.height == layer.height
                    }
            }

        private fun fillsParent(layer: View): Boolean {
            val layout = layer.layoutParams as? FrameLayout.LayoutParams ?: return false
            return layout.width == ViewGroup.LayoutParams.MATCH_PARENT && layout.height == ViewGroup.LayoutParams.MATCH_PARENT
        }

        fun restore(): Boolean {
            wallpaper?.release(view)
            chronos?.let { chronosLayout?.place(it, 0) }
            chronos = null
            var changed = false
            if (view.paddingTop == writtenTop) changed = setPadding(nativeTop)
            for (margin in backdrops.values) changed = margin.restore() || changed
            if (view.clipToPadding != nativeClip) {
                view.clipToPadding = nativeClip
                changed = true
            }
            return changed
        }

        private fun setPadding(top: Int): Boolean {
            if (view.paddingTop == top) return false
            view.setPadding(view.paddingLeft, top, view.paddingRight, view.paddingBottom)
            return true
        }
    }

    private class Margin(private val layer: View) {
        private var nativeTop = (layer.layoutParams as FrameLayout.LayoutParams).topMargin
        private var nativeBottom = (layer.layoutParams as FrameLayout.LayoutParams).bottomMargin
        private var writtenTop = nativeTop
        private var writtenBottom = nativeBottom

        fun place(top: Int, bottom: Int): Boolean {
            val layout = layer.layoutParams as? FrameLayout.LayoutParams ?: return false
            if (layout.topMargin != writtenTop) nativeTop = layout.topMargin
            if (layout.bottomMargin != writtenBottom) nativeBottom = layout.bottomMargin
            writtenTop = nativeTop - top
            writtenBottom = nativeBottom - bottom
            return write(layout, writtenTop, writtenBottom)
        }

        fun restore(): Boolean {
            val layout = layer.layoutParams as? FrameLayout.LayoutParams ?: return false
            val top = if (layout.topMargin == writtenTop) nativeTop else layout.topMargin
            val bottom = if (layout.bottomMargin == writtenBottom) nativeBottom else layout.bottomMargin
            return write(layout, top, bottom)
        }

        private fun write(layout: FrameLayout.LayoutParams, top: Int, bottom: Int): Boolean {
            if (layout.topMargin == top && layout.bottomMargin == bottom) return false
            layout.topMargin = top
            layout.bottomMargin = bottom
            layer.layoutParams = layout
            return layer.parent != null
        }
    }

    companion object {

        fun resolve(dex: HostDex): Class<out FrameLayout>? = dex.optionalMethod("live feed page measurement") {
            searchPackages("com.bilibili.bililive.room.ui.roomv3.vertical.adapter")
            matcher { name("onMeasure"); paramTypes("int", "int"); returnType("void") }
        }?.getMethodInstance(dex.loader)?.declaringClass?.asSubclass(FrameLayout::class.java)
    }
}
