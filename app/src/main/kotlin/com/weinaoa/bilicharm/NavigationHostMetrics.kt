/* SPDX-License-Identifier: GPL-3.0-only
 * Host pixel allocation for HyperModifier's 32dp navigation shadow padding and 4dp bottom gap.
 */
package com.weinaoa.bilicharm

import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarDefaults
import kotlin.math.roundToInt

internal object NavigationHostMetrics {
    const val SHADOW_TOP_DP=32f
    const val BOTTOM_GAP_DP=4f
    val defaultHeight get()=MiuixFloatingTabBarDefaults.Height.value
    fun height(height: Float,safe: Int,lift: Float,density: Float)=
        controlsHeight(height,safe,lift,density)+(SHADOW_TOP_DP*density).roundToInt()
    fun controlsHeight(height: Float,safe: Int,lift: Float,density: Float)=
        (height*density).roundToInt()+bottom(safe,lift,density)
    fun bottom(safe: Int,lift: Float,density: Float)=safe+((BOTTOM_GAP_DP+lift)*density).roundToInt()
    // A weighted parent may remain wider than upstream's centered width cap.
    // Only the glass body, excluding its start padding, owns host-window input.
    fun touchInterval(outerWidth: Int,startInset: Int,maximumWidth: Int,rtl: Boolean): Pair<Int,Int> {
        val inset=startInset.coerceIn(0,outerWidth.coerceAtLeast(0))
        val available=(outerWidth-inset).coerceAtLeast(0)
        val width=maximumWidth.coerceIn(0,available)
        val left=(if(rtl) 0 else inset)+((available-width)/2f).roundToInt()
        return left to left+width
    }
}
