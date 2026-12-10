/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.graphics.Rect
import android.view.View
import java.util.WeakHashMap

/** Keep touch ownership on the actual capsules, including while their window moves. */
internal object GlassTouchRegions {
    private val owners=WeakHashMap<View,MutableMap<String,Rect>>()
    fun publish(owner: View,key: String,boundsOnScreen: Rect) {
        val at=IntArray(2);owner.getLocationOnScreen(at)
        owners.getOrPut(owner) { mutableMapOf() }[key]=Rect(boundsOnScreen).apply { offset(-at[0],-at[1]) }
    }
    fun remove(owner: View,key: String) { owners[owner]?.remove(key) }
    fun clear(owner: View) { owners.remove(owner) }
    fun regions(root: View): List<Rect> = buildList {
        owners.forEach { (owner,bounds) ->
            var ancestor: View?=owner
            while(ancestor!=null && ancestor!==root) ancestor=ancestor.parent as? View
            if(ancestor===root && owner.isShown) {
                val at=IntArray(2);owner.getLocationOnScreen(at)
                bounds.values.forEach { local -> add(Rect(local).apply { offset(at[0],at[1]) }) }
            }
        }
    }
}
