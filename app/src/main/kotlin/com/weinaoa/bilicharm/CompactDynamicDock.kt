/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm
import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
@androidx.annotation.RequiresApi(33)
class CompactDynamicDock(activity: Activity, source: ViewGroup, destination: FrameLayout) {
    private val dock=SoftDetailDock(activity,source,destination,true)
    fun surface()=dock.surface
    internal fun layout(left: Int,right: Int,bottom: Int,parameters: SoftGlassParameters)=dock.layout(left,right,bottom,parameters)
    fun sampling(active: Boolean)=dock.sampling(active)
    fun appearance(dark: Boolean,effects: Boolean,selectedColor: Int,nativeAccent: Boolean=false)=dock.appearance(dark,effects,selectedColor,nativeAccent)
    fun sync()=dock.refresh()
    fun release()=dock.release()
    companion object {
        @JvmStatic fun supports(source: ViewGroup): Boolean {
            val list=SoftDetailAction.read(source)
            return list.size in 4..5 && list.first().bounds.width() > source.width*.2f
        }
    }
}
