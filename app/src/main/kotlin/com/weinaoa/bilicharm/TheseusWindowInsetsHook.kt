// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import java.lang.reflect.Modifier
import java.util.function.Supplier

internal class TheseusWindowInsetsHook(private val settings: Supplier<Config>) {
    private data class EdgesToProject(val top: Boolean, val bottom: Boolean) {
        val needed get() = top || bottom
    }

    fun install(dex: HostDex): Boolean {
        val edgeToEdge = runCatching { installEdgeToEdge(dex) }
            .onFailure { HookRuntime.log("VIDEO_EDGE_SERVICE_UNAVAILABLE: $it") }.getOrDefault(false)
        val contentPadding = runCatching { installContentPadding(dex) }
            .onFailure { HookRuntime.log("VIDEO_CONTENT_PADDING_UNAVAILABLE: $it") }.getOrDefault(false)
        return edgeToEdge || contentPadding
    }

    private fun installEdgeToEdge(dex: HostDex): Boolean {
        val layout = "androidx.core.view.WindowInsetsCompat"
        val entry = dex.optionalMethod("video window insets calculation") {
            matcher { declaredClass("$WINDOW_PACKAGE.ActivityWindowEdgeToEdgePropertyService"); paramTypes(layout, "boolean") }
        } ?: return false
        val calculation = entry.getMethodInstance(dex.loader)
        val activityField = instanceField(calculation.declaringClass, Activity::class.java)
        val projection = PaddingProjection(dex.loader)
        HookRuntime.hookMethod(calculation, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (param.args.lastOrNull() == true) return
                val activity = activityField.get(param.thisObject) as? Activity ?: return
                val desired = edgesFor(activity) ?: return
                val raw = param.args.firstOrNull() ?: return
                param.args[0] = projection.project(raw, desired)
                CompatibilityDiagnostics.record("VIDEO_NATIVE_INSETS top=${desired.top} bottom=${desired.bottom} ime=${projection.keyboardVisible(raw)}")
            }
        })
        return true
    }

    private fun installContentPadding(dex: HostDex): Boolean {
        val entry = dex.optionalMethod("video content padding collector") {
            searchPackages(WINDOW_PACKAGE)
            matcher {
                name("invokeSuspend")
                paramTypes("java.lang.Object")
                returnType("java.lang.Object")
                usingStrings("ActivityWindowPropertyRepository", "from screen size change, insets:")
            }
        } ?: return false
        require(entry.invokes.any {
            it.className == "androidx.core.view.WindowInsetsCompat" &&
                it.name == "getInsets" && it.paramTypeNames == listOf("int")
        })
        require(entry.invokes.any {
            it.name == "setPadding" && it.paramTypeNames == listOf("int", "int", "int", "int")
        })
        val callback = entry.getMethodInstance(dex.loader)
        val serviceType = dex.loader.loadClass("$WINDOW_PACKAGE.ActivityWindowPropertyService")
        val service = instanceField(callback.declaringClass, serviceType)
        val content = instanceField(callback.declaringClass, ViewGroup::class.java)
        val activityField = instanceField(serviceType, Activity::class.java)
        HookRuntime.hookMethod(callback, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val activity = activityField.get(service.get(param.thisObject)) as? Activity ?: return
                val desired = edgesFor(activity) ?: return
                val root = content.get(param.thisObject) as? ViewGroup ?: return
                if (activity.window.findViewById<View>(android.R.id.content) !== root) return
                val imeVisible = activity.hasKeyboardInsets()
                val top = if (desired.top) 0 else root.paddingTop
                val bottom = if (desired.bottom && !imeVisible) 0 else root.paddingBottom
                if (top != root.paddingTop || bottom != root.paddingBottom) {
                    root.setPadding(root.paddingLeft, top, root.paddingRight, bottom)
                }
                CompatibilityDiagnostics.record("VIDEO_CONTENT_INSETS top=${desired.top} bottom=${desired.bottom} ime=$imeVisible")
            }
        })
        return true
    }

    private fun instanceField(owner: Class<*>, type: Class<*>) =
        owner.declaredFields.single { !Modifier.isStatic(it.modifiers) && type.isAssignableFrom(it.type) }
            .apply { isAccessible = true }

    private fun edgesFor(activity: Activity): EdgesToProject? {
        if (!activity.acceptsPortraitInsets(allowFinishing = true)) return null
        if (activity.javaClass.name !in OWNERS) return null
        val config = settings.get()
        val window = activity.window
        val managesTop = window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0
        val managesBottom = window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0
        return EdgesToProject(managesTop && config.b("IMMERSIVE_STATUS_BAR"),
            managesBottom && config.b("NAVIGATION_EDGE_TO_EDGE")).takeIf { it.needed }
    }

    private class PaddingProjection(loader: ClassLoader) {
        private val layout = "androidx.core.view.WindowInsetsCompat"
        val argumentType = loader.loadClass(layout)
        private val editor = loader.loadClass("$layout\$Builder")
        private val typeConstants = loader.loadClass("$layout\$Type")
        private val values = loader.loadClass("androidx.core.graphics.Insets")
        private val int = Int::class.javaPrimitiveType
        private val start = editor.getConstructor(argumentType)
        private val finish = editor.getMethod("build")
        // The host can rename DisplayCutoutCompat while retaining the AndroidX method names.
        private val displayCutout = editor.getMethod("setDisplayCutout", argumentType.getMethod("getDisplayCutout").returnType)
        private val visibility = argumentType.getMethod("isVisible", int)
        private val createEdges = values.getMethod("of", int, int, int, int)
        private val coordinates = listOf("left", "top", "right", "bottom").map(values::getField)
        private val zero = checkNotNull(values.getField("NONE").get(null))
        private val status = singleType("statusBars")
        private val cutout = singleType("displayCutout")
        private val navigation = singleType("navigationBars")
        private val tappable = singleType("tappableElement")
        private val keyboard = singleType("ime")
        private val visibleEdges = Layer("getInsets", "setInsets")
        private val reliableEdges = Layer("getInsetsIgnoringVisibility", "setInsetsIgnoringVisibility")

        private fun singleType(name: String): Int = typeConstants.getMethod(name).invoke(null) as Int

        fun keyboardVisible(raw: Any): Boolean = visibility.invoke(raw, keyboard) as Boolean

        /** Only the padding service sees this projection. Other host readers keep the original object. */
        fun project(raw: Any, plan: EdgesToProject): Any {
            val buffer = start.newInstance(raw)
            if (plan.top) {
                clearBoth(buffer, status)
                clearBoth(buffer, cutout)
                displayCutout.invoke(buffer, null)
            }
            if (plan.bottom) clearBoth(buffer, navigation)
            preserveUnmanagedTappable(raw, buffer, visibleEdges, plan)
            preserveUnmanagedTappable(raw, buffer, reliableEdges, plan)
            return checkNotNull(finish.invoke(buffer))
        }

        private fun clearBoth(buffer: Any, source: Int) {
            visibleEdges.set(buffer, source, zero)
            reliableEdges.set(buffer, source, zero)
        }

        private fun preserveUnmanagedTappable(raw: Any, buffer: Any, layer: Layer, plan: EdgesToProject) {
            val original = layer.read(raw, tappable)
            val (left, top, right, bottom) = coordinates.map { it.getInt(original) }
            val projected = VideoInsetEdges(left, top, right, bottom).without(plan.top, plan.bottom)
            val result = checkNotNull(createEdges.invoke(null, projected.left, projected.top, projected.right, projected.bottom))
            layer.set(buffer, tappable, result)
        }

        private inner class Layer(reader: String, writer: String) {
            private val get = argumentType.getMethod(reader, int)
            private val put = editor.getMethod(writer, int, values)
            fun read(raw: Any, type: Int): Any = checkNotNull(get.invoke(raw, type))
            fun set(buffer: Any, type: Int, inset: Any) { put.invoke(buffer, type, inset) }
        }
    }

    private companion object {
        const val WINDOW_PACKAGE = "com.bilibili.ship.theseus.united.page.activitywindow"
        val OWNERS = setOf(UNITED_VIDEO, UNITED_PLAYLIST)
    }
}
