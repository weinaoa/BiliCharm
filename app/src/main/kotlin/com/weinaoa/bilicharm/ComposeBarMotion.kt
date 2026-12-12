// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.graphics.Rect
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt
import org.luckypray.dexkit.query.enums.StringMatchType

internal class ComposeBarMotion(dex: HostDex) {
    private val loader = dex.loader
    private val ui = "androidx.compose.ui"
    private val modifierType = resolve("$ui.Modifier")
    private val intType = Int::class.javaPrimitiveType!!
    private val floatType = Float::class.javaPrimitiveType!!
    private val placementScopeType = resolve("$ui.layout.Placeable\$PlacementScope")
    private val placeableType = resolve("$ui.layout.Placeable")
    private val arrange = resolve("kotlin.jvm.functions.Function1")
    private val measurePolicy = resolve("kotlin.jvm.functions.Function3")

    private val rootModifier = modifierType.getField("Companion").get(null)
    private val append = modifierType.getMethod("then", modifierType)
    private val installLayout = composeStatic("layout.LayoutModifierKt", "layout", modifierType, measurePolicy)
    private val clipViewport = composeStatic("draw.ClipKt", "clipToBounds", modifierType)
    private val fade = composeStatic("draw.AlphaKt", "alpha", modifierType, floatType)
    private val result = resolve("$ui.layout.MeasureScope").getMethod("layout", intType, intType, Map::class.java, arrange)
    private val renderUnit = resolve("kotlin.Unit").getField("INSTANCE").get(null)
    private val unwrapConstraints = resolve("$ui.unit.Constraints").getMethod("unbox-impl")
    private val measureChild = dex.method("Compose measurable child") {
        matcher {
            declaredClass("$ui.layout.Measurable"); name("measure-", StringMatchType.StartsWith)
            paramTypes("long"); returnType("$ui.layout.Placeable")
        }
    }.getMethodInstance(loader)
    private val childHeight = placeableType.getMethod("getHeight")
    private val childWidth = placeableType.getMethod("getWidth")
    private val position = placementScopeType.getMethod("place", placeableType, intType, intType, floatType)
    private val constraints by lazy { resolve("$ui.unit.ConstraintsKt") }
    private val roomForChild by lazy {
        constraints.declaredMethods.single { it.name.startsWith("offset-") &&
            it.parameterTypes.contentEquals(arrayOf(Long::class.javaPrimitiveType, intType, intType)) }
    }
    private val fitHeight by lazy {
        constraints.declaredMethods.single { it.name.startsWith("constrainHeight-") &&
            it.parameterTypes.contentEquals(arrayOf(Long::class.javaPrimitiveType, intType)) }
    }
    private val pixelsPerDp by lazy { resolve("$ui.unit.Density").getMethod("getDensity") }

    private fun resolve(type: String): Class<*> = loader.loadClass(type)

    private fun composeStatic(owner: String, name: String, vararg arguments: Class<*>) =
        resolve("$ui.$owner").getMethod(name, *arguments)

    private inner class LayoutPass(val scope: Any?, private val measurable: Any?, val limits: Long) {
        fun measure(childLimits: Long = limits): Any = measureChild.invoke(measurable, childLimits)

        fun finish(child: Any, height: Int, y: Int = 0): Any {
            val placement = hostCallback(arrange, "BiliCharm child placement") { _, args ->
                position.invoke(args[0], child, 0, y, 0f)
                renderUnit
            }
            return result.invoke(scope, childWidth.invoke(child), height, emptyMap<Any, Any>(), placement)
        }
    }

    private fun layout(modifier: Any, block: LayoutPass.() -> Any): Any {
        val callback = hostCallback(measurePolicy, "BiliCharm layout") { _, args ->
            LayoutPass(args[0], args[1], unwrapConstraints.invoke(args[2]) as Long).block()
        }
        return installLayout.invoke(null, modifier, callback)
    }

    fun apply(base: Any?, fraction: Float, keepBottom: Int = 0, minimumHeight: Int = 0,
              measured: (Int) -> Unit = {}): Any? {
        val progress = fraction.coerceIn(0f, 1f)
        val clipped = clipViewport.invoke(null, rootModifier)
        val shaded = fade.invoke(null, clipped, HomeBarSync.opacity(progress))
        val outer = layout(shaded) {
            val child = measure()
            val fullHeight = maxOf(childHeight.invoke(child) as Int, minimumHeight)
            measured(fullHeight)
            val frame = MainBottomGeometry.collapseFrame(fullHeight, keepBottom, progress)
            finish(child, frame.height, frame.childY)
        }
        return append.invoke(outer, base)
    }

    fun reserveSpace(base: Any, bottomDp: Float): Any? = reserveSpace(base) { bottomDp }

    fun reserveSpace(base: Any, bottomDp: () -> Float): Any? {
        val spacer = layout(rootModifier) {
            val bottom = (bottomDp() * (pixelsPerDp.invoke(scope) as Float)).roundToInt().coerceAtLeast(0)
            val child = measure(roomForChild.invoke(null, limits, 0, -bottom) as Long)
            val height = childHeight.invoke(child) as Int
            val requested = height + bottom.coerceAtMost(Int.MAX_VALUE - height)
            finish(child, fitHeight.invoke(null, limits, requested) as Int)
        }
        return append.invoke(base, spacer)
    }

    companion object {
        fun navigationOverlap(activity: Activity, root: View): Int {
            val window = activity.window.decorView
            if (root.rootView !== window) return 0
            val bars = ViewCompat.getRootWindowInsets(window) ?: return 0
            val systemStrip = bars.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom
            val available = screenBounds(window)
            available.top = (available.bottom - systemStrip).coerceAtLeast(available.top)
            return if (available.intersect(screenBounds(root))) available.height() else 0
        }

        private fun screenBounds(view: View): Rect {
            val origin = IntArray(2)
            view.getLocationOnScreen(origin)
            return Rect(origin[0], origin[1], origin[0] + view.width, origin[1] + view.height)
        }
    }
}
