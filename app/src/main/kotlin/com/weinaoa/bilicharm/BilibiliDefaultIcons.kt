/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import com.weinaoa.bilicharm.hypermodifier.runtime.NativeTabIconPair
import com.weinaoa.bilicharm.hypermodifier.runtime.NativeTabIconSnapshotter
import java.lang.reflect.Proxy
import androidx.core.graphics.drawable.toDrawable

internal data class BilibiliDefaultIconUrls(val unselected: String,val selected: String)

/** Use the same default image URLs and decoder as TabHost, independently of its active garb. */
internal class BilibiliDefaultIcons(private val host: Activity) {
    private class Entry(val urls: BilibiliDefaultIconUrls?,val view: ImageView) {
        val requests=mutableListOf<Any>()
        var normal: Bitmap?=null
        var active: Bitmap?=null
    }
    private val entries=mutableMapOf<String,Entry>()
    private val snapshots=NativeTabIconSnapshotter(host.resources,includeMonochrome=false)
    private val handler=Handler(Looper.getMainLooper())
    private var released=false
    // Start decoding when binding the host models, before Compose takes its first snapshot.
    fun prepare(item: SoftDockItem) {
        val key = item.key
        if (released || key == "publish" || key == "search") return
        val urls = item.defaultIconUrls
        val previous = entries[key]
        if (previous != null && previous.urls == urls) return
        val view = create(key) ?: return
        previous?.requests?.toList()?.forEach(::close)
        val entry = Entry(urls, view)
        entries[key] = entry
        if (urls != null) {
            load(key, entry, urls.unselected, false)
            load(key, entry, urls.selected, true)
        }
    }

    fun snapshot(key: String, selected: Boolean): NativeTabIconPair? {
        val view = entries[key]?.view ?: return null
        return snapshots.snapshot(view, view, selected)
    }
    fun release() {
        released=true
        entries.values.flatMap { it.requests.toList() }.forEach(::close)
        entries.clear()
    }
    private fun close(source: Any) { runCatching { Reflector.callMethod(source,"close") } }
    private fun load(key: String,entry: Entry,url: String,selected: Boolean) {
        var source: Any?=null
        runCatching {
            val loaderType=Class.forName("com.bilibili.lib.image2.BiliImageLoader",false,host.classLoader)
            val loader=loaderType.getField("INSTANCE").get(null)
            val measure=Reflector.callMethod(loader,"acquire",host)
            val target=Reflector.callMethod(measure,"with",host.window.decorView)
            val request=Reflector.callMethod(target,"asDecodedImage")
            val configured=Reflector.callMethod(request,"url",url)
            val data=Reflector.callMethod(configured,"submit") ?: return
            source=data;entry.requests.add(data)
            val type=Class.forName("com.bilibili.lib.image2.bean.ImageDataSubscriber",false,host.classLoader)
            val subscriber=Proxy.newProxyInstance(host.classLoader,arrayOf(type)) { proxy,method,args ->
                when(method.name) {
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy===args?.firstOrNull()
                    "toString" -> "BiliCharmDefaultTabImage"
                    "onResult","onFailure","onCancellation" -> {
                        // Copy before closing the host's image holder; never retain a borrowed bitmap.
                        val bitmap=if(method.name=="onResult") runCatching {
                            val holder=Reflector.callMethod(data,"getResult")
                            (Reflector.callMethod(holder,"get") as? Bitmap)?.copy(Bitmap.Config.ARGB_8888,false)
                        }.getOrNull() else null
                        handler.post {
                            if(!entry.requests.remove(data)) { bitmap?.recycle();return@post }
                            close(data)
                            if(released || entries[key]!==entry) { bitmap?.recycle();return@post }
                            if(bitmap!=null) {
                                if(selected)entry.active=bitmap else entry.normal=bitmap
                                val normal=entry.normal;val active=entry.active
                                if(normal!=null && active!=null) entry.view.setImageDrawable(selector(
                                    normal.toDrawable(host.resources), active.toDrawable(host.resources)))
                            }
                        }
                        null
                    }
                    else -> null
                }
            }
            Reflector.callMethod(data,"subscribe",subscriber)
        }.onFailure {
            source?.let { entry.requests.remove(it);close(it) }
            // Retain the host's bundled vector fallback, as native TabHost does on load failure.
        }
    }
    private fun selector(normal: Drawable,selected: Drawable) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_selected),selected)
        addState(intArrayOf(),normal)
    }
    private fun create(key: String): ImageView? {
        val name=when(key) {
            "home" -> "home"
            "following","dynamic" -> "moments"
            "shop" -> "shopping"
            "mine" -> "mine"
            else -> return null
        }
        fun drawable(state: String) = host.resources.externalIdentifier("ic_vector_tab_bar_${name}_$state","drawable",host.packageName)
            .takeIf { it!=0 }?.let { host.resources.getDrawable(it,null).mutate() }
        val normal=drawable("default") ?: return null
        val selected=drawable("selected") ?: return null
        return ImageView(host).apply {
            setImageDrawable(selector(normal,selected))
        }
    }
}
