// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.graphics.Rect
import android.graphics.Region
import android.os.Looper
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.function.Consumer

/** Keeps the Chronos wallpaper, video and danmaku in the coordinates of the live feed page. */
internal class LiveRoomChronosLayout private constructor(
    private val sendGeometry: Method,
    private val danmaku: DanmakuRegion,
) {
    private class Binding(val view: WeakReference<View>) {
        var geometry: Any? = null
    }

    private val offsets = WeakHashMap<View, Int>()
    private val bindings = WeakHashMap<Any, Binding>()
    private val controllers = WeakHashMap<View, WeakReference<Any>>()
    private val requestOffset = ThreadLocal<Int>()

    fun manages(view: View): Boolean = bindings.values.any { it.view.get() === view }

    fun place(view: View, offset: Int) {
        val previous = offsets[view] ?: 0
        if (previous == offset) return
        if (offset == 0) offsets.remove(view) else offsets[view] = offset
        // The host can keep the same player size while the page gains or loses its status inset.
        view.post {
            if (!view.isAttachedToWindow || (offsets[view] ?: 0) != offset) return@post
            for ((service, binding) in bindings.entries.toList()) {
                val geometry = binding.geometry ?: continue
                if (binding.view.get() !== view) continue
                runCatching { sendGeometry.invoke(service, geometry) }
                    .onFailure { HookRuntime.log("LIVE_STATUS_CHRONOS_GEOMETRY: $it") }
            }
            controllers[view]?.get()?.let { controller ->
                if (renderer(danmaku.container.get(controller) as? View) === view) {
                    runCatching { danmaku.refresh.invoke(controller) }
                        .onFailure { HookRuntime.log("LIVE_STATUS_CHRONOS_DANMAKU: $it") }
                }
            }
        }
    }

    private fun offset(service: Any?): Int =
        bindings[service]?.view?.get()?.let { offsets[it] } ?: 0

    private fun hookDanmaku() {
        HookRuntime.hookMethod(danmaku.calculate, object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!isMainThread()) return
                val controller = param.thisObject ?: return
                val view = renderer(danmaku.container.get(controller) as? View) ?: return
                val known = controllers[view]?.get() === controller
                if (!known) controllers[view] = WeakReference(controller)
                val offset = offsets[view] ?: return
                val position = param.result?.let { danmaku.origin.invoke(it) } as? FloatArray ?: return
                moveOrigin(position, offset, danmaku.density.getFloat(controller))
            }
        })
    }

    private class DanmakuRegion(
        val calculate: Method,
        val origin: Method,
        val refresh: Method,
        val container: Field,
        val density: Field,
    )

    companion object {
        internal const val VIEW_ID = "player_chronos_view"
        private const val REQUEST = "com.bilibili.bilibili.chronos.methods.send.LiveVideoSizeChange\$Request"
        private const val VISIBLE_RECT = "com.bilibili.bilibili.chronos.methods.receive.VisibleRect"

        fun install(dex: HostDex): LiveRoomChronosLayout {
            val build = dex.method("live Chronos video geometry") {
                matcher { paramCount(2); returnType(REQUEST); usingStrings("LiveLog") }
            }
            val builder = build.getMethodInstance(dex.loader)
            require(builder.parameterTypes[1] == Float::class.javaPrimitiveType)
            val origin = builder.returnType.getMethod("getOrigin")
            require(origin.returnType == FloatArray::class.java)
            val dispatch = build.callers.distinctBy { it.descriptor }.single { method ->
                method.name == "invokeSuspend" && method.invokes.any { it.name == "onVideoSizeChanged" }
            }
            val owner = dispatch.usingFields.map { it.field }.distinctBy { it.descriptor }.single {
                it.className == dispatch.className &&
                    it.typeName.startsWith("com.bilibili.bililive.room.ui.danmaku.chronos.handler.")
            }.getFieldInstance(dex.loader).apply { isAccessible = true }
            val geometrySender = dex.method("live Chronos geometry dispatch") {
                matcher {
                    declaredClass(owner.type)
                    paramTypes(builder.parameterTypes[0].name)
                    returnType("void")
                }
            }.getMethodInstance(dex.loader).apply { isAccessible = true }
            val init = dex.method("live Chronos container binding") {
                searchPackages("com.bilibili.bilibili.chronos.protocol")
                matcher { name("innerInit"); paramCount(11); returnType("java.lang.Object") }
            }.getMethodInstance(dex.loader)
            val containerArg = init.parameterTypes.indices.single { init.parameterTypes[it] == ViewGroup::class.java }
            require(init.declaringClass.isAssignableFrom(owner.type))
            val playerTop = dex.method("live Chronos gesture origin") {
                matcher {
                    declaredClass(init.declaringClass)
                    name("getInnerChronosWithPlayerMarginTop")
                    paramCount(0)
                    returnType("java.lang.Integer")
                }
            }.getMethodInstance(dex.loader)
            val layout = LiveRoomChronosLayout(geometrySender, resolveDanmaku(dex, builder.parameterTypes[0]))
            HookRuntime.hookMethod(init, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val service = param.thisObject ?: return
                    if (!owner.type.isInstance(service) || !isMainThread()) return
                    val container = param.args[containerArg] as? ViewGroup ?: return
                    val view = renderer(container) ?: return
                    layout.bindings[service] = Binding(WeakReference(view))
                }
            })
            HookRuntime.hookMethod(geometrySender, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (isMainThread()) layout.bindings[param.thisObject]?.geometry = param.args[0]
                }
            })
            HookRuntime.hookMethod(dispatch.getMethodInstance(dex.loader), object : MethodHook() {
                override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                    if (!isMainThread()) return chain.proceed()
                    val previous = layout.requestOffset.get()
                    val receiver = owner.get(chain.thisObject)
                    layout.requestOffset.set(layout.offset(receiver))
                    return try {
                        chain.proceed()
                    } finally {
                        if (previous == null) layout.requestOffset.remove() else layout.requestOffset.set(previous)
                    }
                }
            })
            HookRuntime.hookMethod(builder, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val offset = layout.requestOffset.get()?.takeIf { it > 0 } ?: return
                    val position = param.result?.let { origin.invoke(it) } as? FloatArray ?: return
                    moveOrigin(position, offset, param.args[1] as Float)
                }
            })
            HookRuntime.hookMethod(playerTop, object : MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!isMainThread()) return
                    val offset = layout.offset(param.thisObject)
                    val top = param.result as? Int ?: return
                    if (offset > 0) param.result = top + offset
                }
            })
            layout.hookDanmaku()
            HookRuntime.log("LIVE_STATUS_CHRONOS_READY")
            return layout
        }

        // The player surface exists independently of the optional Chronos protocol.
        fun installSurfaceHook(layout: LiveRoomChronosLayout?) {
            val gather = SurfaceView::class.java.getMethod("gatherTransparentRegion", Region::class.java)
            HookRuntime.hookMethod(gather, object : MethodHook() {
                override fun intercept(chain: XposedInterface.Chain, logger: Consumer<Throwable>): Any? {
                    if (!isMainThread()) return chain.proceed()
                    val surface = chain.thisObject as SurfaceView
                    val region = chain.args[0] as? Region ?: return chain.proceed()
                    val playerInset = LiveRoomStatusLayout.playerInset(surface)
                    val inset = if (playerInset > 0) playerInset else layout?.let {
                        generateSequence<View>(surface) { view -> view.parent as? View }
                            .firstNotNullOfOrNull(it.offsets::get)
                    } ?: return chain.proceed()
                    val at = IntArray(2).also(surface::getLocationInWindow)
                    val strip = Rect(at[0], at[1], at[0] + surface.width, at[1] + minOf(inset, surface.height))
                    val original = if (playerInset > 0) null else Region(region).apply { op(strip, Region.Op.INTERSECT) }
                    val result = chain.proceed()
                    // A SurfaceView can punch through the previous frame before the
                    // loading cover disappears. Keep that strip in the window buffer.
                    region.op(strip, Region.Op.DIFFERENCE)
                    if (original != null) region.op(original, Region.Op.UNION)
                    return result
                }
            })
        }

        private fun resolveDanmaku(dex: HostDex, playerSize: Class<*>): DanmakuRegion {
            val bounds = dex.method("live Chronos danmaku bounds") {
                searchPackages("com.bilibili.bililive.room.ui.danmaku.chronos.controller")
                matcher { paramTypes(playerSize.name); returnType(VISIBLE_RECT) }
            }
            require(bounds.invokes.any { it.name == "setOrigin" && it.className == VISIBLE_RECT })
            val calculate = bounds.getMethodInstance(dex.loader)
            val origin = calculate.returnType.getMethod("getOrigin")
            require(origin.returnType == FloatArray::class.java)
            val refresh = bounds.callers.distinctBy { it.descriptor }.single {
                it.className == bounds.className && it.paramCount == 0 && it.returnTypeName == "void" &&
                    it.invokes.any { call -> call.name == "setVisibleRect" }
            }.getMethodInstance(dex.loader).apply { isAccessible = true }
            val container = calculate.declaringClass.declaredFields.single {
                it.type == ViewGroup::class.java
            }.apply { isAccessible = true }
            val density = bounds.usingFields.map { it.field }.distinctBy { it.descriptor }.single {
                it.className == bounds.className && it.typeName == "float"
            }.getFieldInstance(dex.loader).apply { isAccessible = true }
            return DanmakuRegion(calculate, origin, refresh, container, density)
        }

        private fun renderer(container: View?): View? {
            container ?: return null
            val id = container.resources.externalIdentifier(VIEW_ID, "id", container.context.packageName)
            if (id == 0) return null
            return generateSequence(container) { it.parent as? View }.firstOrNull { it.id == id }
        }

        private fun moveOrigin(position: FloatArray, offset: Int, scale: Float) {
            if (position.size == 2 && scale.isFinite() && scale > 0f) position[1] += offset / scale
        }

        private fun isMainThread() = Looper.myLooper() == Looper.getMainLooper()
    }
}
