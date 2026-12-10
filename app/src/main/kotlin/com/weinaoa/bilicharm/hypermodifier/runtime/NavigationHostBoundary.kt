/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm.hypermodifier.runtime

import com.weinaoa.bilicharm.SoftGlassParameters
import java.util.concurrent.CopyOnWriteArrayList

/** Only the host's three toolbar identities differ from the upstream app registry. */
internal object NavigationBarGeometryTargets {
    const val HOME="Bilibili"
    const val VIDEO="Bilibili video comments"
    const val DYNAMIC="Bilibili dynamic comments"
    val all=listOf(NavigationBarGeometryTarget(HOME,"主页底栏"),
        NavigationBarGeometryTarget(VIDEO,"视频评论底栏"),NavigationBarGeometryTarget(DYNAMIC,"动态评论底栏"))
    val defaultKey=HOME
}

/** The exact settings keys read by upstream; no substitute renderer or parameter mapping. */
internal object ModuleSettings {
    @Volatile @JvmField var navigationGlassParameters=NavigationGlassParameters.Default.encode()
    @Volatile @JvmField var hyperGlassifyHiddenNavigationLift=ModuleDefaultValues.HYPER_GLASSIFY_HIDDEN_NAVIGATION_LIFT
    const val deviceModeOverride=0
    private var geometry=""
    private val listeners=CopyOnWriteArrayList<()->Unit>()
    fun onChanged(callback: ()->Unit) { listeners.add(callback) }
    @Synchronized fun publish(value: SoftGlassParameters) {
        val raw=value.navigation.encode()
        val dimensions=value.geometry.encode()
        if(raw==navigationGlassParameters && value.lift==hyperGlassifyHiddenNavigationLift && dimensions==geometry) return
        navigationGlassParameters=raw;hyperGlassifyHiddenNavigationLift=value.lift
        if(dimensions!=geometry) { geometry=dimensions;NavigationBarGeometryBridge.applyRaw(dimensions) }
        listeners.forEach { it() }
    }
}

// NativeGpuBackdrop's upstream rectangle contract; window acquisition remains host-specific.
internal data class ViewBackdropBounds(val left: Int,val top: Int,val width: Int,val height: Int)
