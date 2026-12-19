/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm
import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
@androidx.annotation.RequiresApi(33)
class VideoCommentDock(activity: Activity, source: ViewGroup, destination: FrameLayout,
    targetKey: String=com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryTargets.VIDEO) {
    private val dock=SoftDetailDock(activity,source,destination,false,targetKey)
    internal fun bindCommentInput(next: ViewGroup) = dock.bindCommentInput(next)
    fun surface()=dock.surface
    internal fun layout(left: Int,right: Int,bottom: Int,parameters: SoftGlassParameters)=dock.layout(left,right,bottom,parameters)
    fun sampling(active: Boolean)=dock.sampling(active)
    fun appearance(dark: Boolean,effects: Boolean)=dock.appearance(dark,effects)
    fun release()=dock.release()
}
