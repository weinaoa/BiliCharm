// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.function.Consumer

/** Extend the host's static wallpaper into the bars using its existing image transform. */
internal class LiveRoomWallpaper private constructor(
    private val imageImplementation: Method,
    private val hierarchyGetter: Method,
    private val imageBounds: Method,
    private val imageField: Field,
) {
    private val bindings = WeakHashMap<View, Extension>()

    fun bind(page: View, cover: ImageView?): Boolean {
        val implementation = cover?.takeIf(imageImplementation.declaringClass::isInstance)
            ?.let { imageImplementation.invoke(it) }
        val hierarchy = implementation?.takeIf(hierarchyGetter.declaringClass::isInstance)
            ?.let { hierarchyGetter.invoke(it) }
        val drawable = hierarchy?.takeIf(imageBounds.declaringClass::isInstance)
            ?.let { imageField.get(it) as? Drawable }
        val bitmap = (drawable?.current as? BitmapDrawable)?.bitmap
        if (cover == null || hierarchy == null || bitmap == null || bitmap.isRecycled) {
            release(page)
            return false
        }
        val current = bindings[page]
        if (current == null || current.cover.get() !== cover || current.hierarchy.get() !== hierarchy || current.bitmap !== bitmap) {
            bindings[page] = Extension(cover, hierarchy, bitmap)
            page.invalidate()
        }
        return true
    }

    fun release(page: View) {
        if (bindings.remove(page) != null) page.invalidate()
    }

    private fun draw(page: View, artwork: Extension, canvas: Canvas) {
        val cover = artwork.cover.get()?.takeIf { it.isShown } ?: return
        val hierarchy = artwork.hierarchy.get() ?: return
        val bitmap = artwork.bitmap
        if (bitmap.isRecycled || (!canvas.isHardwareAccelerated && bitmap.config == Bitmap.Config.HARDWARE)) return
        artwork.bounds.setEmpty()
        imageBounds.invoke(hierarchy, artwork.bounds)
        if (artwork.bounds.isEmpty) return
        artwork.bounds.offset((cover.left + cover.paddingLeft).toFloat(), (cover.top + cover.paddingTop).toFloat())
        artwork.updateShader()
        artwork.paint.alpha = (cover.alpha * 255f).toInt()
        if (cover.top > 0) {
            canvas.drawRect(0f, 0f, page.width.toFloat(), cover.top.toFloat(), artwork.paint)
        }
        if (cover.bottom < page.height) {
            canvas.drawRect(0f, cover.bottom.toFloat(), page.width.toFloat(), page.height.toFloat(), artwork.paint)
        }
    }

    private class Extension(cover: ImageView, hierarchy: Any, val bitmap: Bitmap) {
        val cover = WeakReference(cover)
        val hierarchy = WeakReference(hierarchy)
        val bounds = RectF()
        private val projected = RectF()
        private val matrix = Matrix()
        private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.MIRROR)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = this@Extension.shader }

        fun updateShader() {
            if (bounds == projected) return
            projected.set(bounds)
            matrix.setScale(bounds.width() / bitmap.width, bounds.height() / bitmap.height)
            matrix.postTranslate(bounds.left, bounds.top)
            shader.setLocalMatrix(matrix)
        }
    }

    companion object {
        fun install(dex: HostDex): LiveRoomWallpaper {
            val getImplementation = dex.method("live cover image implementation") {
                matcher {
                    declaredClass("com.bilibili.lib.image2.view.BiliImageView")
                    name("getImageImpl\$imageloader_release")
                    paramCount(0)
                    usingStrings("imageViewImpl")
                }
            }.getMethodInstance(dex.loader)
            val initialize = dex.method("live cover image initialization") {
                matcher {
                    declaredClass(getImplementation.declaringClass)
                    paramTypes("android.content.Context")
                    returnType("void")
                    usingStrings("imageViewImpl")
                }
            }
            val implementation = initialize.invokes.distinctBy { it.descriptor }.single {
                it.name == "<init>" && it.paramCount == 1
            }.getConstructorInstance(dex.loader).declaringClass
            require(getImplementation.returnType.isAssignableFrom(implementation))
            val getHierarchy = dex.method("live cover hierarchy") {
                matcher {
                    declaredClass(implementation)
                    paramCount(0)
                    returnType("com.facebook.drawee.generic.GenericDraweeHierarchy")
                }
            }.getMethodInstance(dex.loader).apply { isAccessible = true }
            val getBounds = dex.method("live cover fitted image bounds") {
                matcher {
                    declaredClass("com.facebook.drawee.generic.GenericDraweeHierarchy")
                    name("getActualImageBounds")
                    paramTypes("android.graphics.RectF")
                    returnType("void")
                }
            }
            val boundsMethod = getBounds.getMethodInstance(dex.loader)
            require(getHierarchy.returnType.isAssignableFrom(boundsMethod.declaringClass))
            val image = getBounds.usingFields.map { it.field }.distinctBy { it.descriptor }
                .single { it.className == getBounds.className }
                .getFieldInstance(dex.loader).apply { isAccessible = true }
            require(Drawable::class.java.isAssignableFrom(image.type))
            val render = ViewGroup::class.java.getDeclaredMethod("dispatchDraw", Canvas::class.java)
            val wallpaper = LiveRoomWallpaper(getImplementation, getHierarchy, boundsMethod, image)
            HookRuntime.hookMethod(render, object : MethodHook() {
                override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                    val page = chain.thisObject as View
                    val artwork = wallpaper.bindings[page] ?: return chain.proceed()
                    runCatching { wallpaper.draw(page, artwork, chain.args[0] as Canvas) }
                        .onFailure(logger::accept)
                    return chain.proceed()
                }
            })
            HookRuntime.log("LIVE_STATUS_WALLPAPER_READY")
            return wallpaper
        }
    }
}
