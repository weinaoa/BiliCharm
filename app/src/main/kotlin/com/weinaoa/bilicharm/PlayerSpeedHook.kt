/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Application
import android.os.Build
import android.view.View
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.function.Supplier

internal class PlayerSpeedHook(private val settings: Supplier<Config>) {
    fun install(dex: HostDex) {
        val loader = dex.loader
        if (Build.VERSION.SDK_INT >= 28 && Application.getProcessName() != "tv.danmaku.bili") return
        PlayerSpeedDiagnostics.install(loader)
        val config = settings.get()
        val story = if (config.b("PLAYER_LONG_PRESS_SPEED_LOCK")) {
            runCatching { FeatureAdapter.STORY.install { StorySpeedLock.install(dex, settings) } }
                .onFailure { HookRuntime.log("STORY_SPEED_LOCK_UNSUPPORTED: $it") }.getOrNull()
        } else null
        if (config.b("STORY_DISABLE_LONG_PRESS_MENU")) {
            runCatching { FeatureAdapter.STORY_MENU.install { StorySpeedLock.installMenu(dex, settings, story) } }
                .onFailure { HookRuntime.log("STORY_MENU_UNSUPPORTED: $it") }
        }
        val types = SpeedWidgets.types(dex)
        if (settings.get().b("PLAYER_TRIPLE_SPEED_MENU")) {
            FeatureAdapter.MENU.install { NativeMenus(settings, loader).install(types) }
        } else {
            HookRuntime.log("PLAYER_SPEED_MENU_SKIPPED")
        }
        val hold = TemporaryPlayback(settings)
        FeatureAdapter.SPEED.install { hold.install(dex, types) }
    }

    private class NativeMenus(private val settings: Supplier<Config>, private val loader: ClassLoader) {
        private data class Override(val original: FloatArray, val expanded: FloatArray)
        private val adapterSpeeds = Collections.synchronizedMap(WeakHashMap<Any, Override>())
        private val factoryDepth = ThreadLocal<Int>()

        fun install(types: List<Class<*>>) {
            for (type in types.filter { it.superclass?.name == "androidx.recyclerview.widget.RecyclerView\$Adapter" }) {
                installAdapter(type)
            }
            if (enabled()) installSettingsRows()
        }

        private fun enabled() = settings.get().b("PLAYER_TRIPLE_SPEED_MENU")

        private fun installAdapter(type: Class<*>) {
            val options = type.declaredFields.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.type == FloatArray::class.java
            }?.apply { isAccessible = true }
            val method = type.declaredMethods.singleOrNull { candidate ->
                val args = candidate.parameterTypes
                candidate.returnType == Void.TYPE && args.firstOrNull() == floatType &&
                    (args.size == 1 || (args.size == 2 && args[1] == List::class.java))
            } ?: return
            if (options == null && method.parameterCount == 1) return

            HookRuntime.hookMethod(method, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val instance = param.thisObject ?: return
                    if (options != null) {
                        expandArray(options, instance)
                    } else if (enabled()) {
                        val native = param.args[1] as? List<*> ?: return
                        val expanded = expandModels(native) ?: return
                        param.args[1] = expanded
                        FeatureProbe.MENU.applied()
                        HookRuntime.log("PLAYER_SPEED_MENU native=3.0 adapter=" + type.name)
                    }
                }
            })
        }

        private fun expandArray(field: Field, instance: Any) = synchronized(adapterSpeeds) {
            val current = field.get(instance) as? FloatArray ?: return@synchronized
            val previous = adapterSpeeds.remove(instance)
            val native = if (current === previous?.expanded) previous.original else current
            val target = if (enabled()) PlayerSpeedPolicy.menu(native) else native
            if (target !== current) field.set(instance, target)
            if (target !== native) {
                adapterSpeeds[instance] = Override(native, target)
                FeatureProbe.MENU.applied()
                HookRuntime.log("PLAYER_SPEED_MENU native=3.0 adapter=" + instance.javaClass.name)
            }
        }

        private fun expandModels(native: List<*>): List<*>? {
            val model = native.firstOrNull()?.javaClass ?: return null
            if (!model.name.startsWith("com.bilibili.playerbizcommonv2.utils.") ||
                native.any { it?.javaClass != model }) return null
            val speed = model.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type == floatType }
                ?.apply { isAccessible = true } ?: return null
            val position = PlayerSpeedPolicy.extraPosition(native.map { speed.getFloat(it) }) ?: return null
            val constructor = model.getDeclaredConstructor(floatType, Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }
            return native.toMutableList().apply {
                add(position, constructor.newInstance(PlayerSpeedPolicy.EXTRA_SPEED, false))
            }
        }

        private fun installSettingsRows() {
            val fullscreen = "com.bilibili.playerbizcommonv2.widget.setting.PlayerSettingFunctionWidget2"
            val owners = listOf(fullscreen, "com.bilibili.ship.theseus.united.page.toolbar.MenuService",
                "com.bilibili.video.story.setting.StoryMenuService")
            val factories = owners.mapNotNull { load(loader, it) }.flatMap { it.declaredMethods.asList() }.filter {
                !Modifier.isStatic(it.modifiers) && it.returnType.name == "com.bilibili.app.gemini.ui.RunningUIComponent" &&
                    (it.parameterTypes.any { parameter ->
                        parameter.name == "com.bilibili.playerbizcommonv2.widget.setting.channel.VideoSettingType"
                    } || (it.declaringClass.name == fullscreen && it.parameterCount == 0))
            }
            if (factories.isEmpty()) return
            val collections = load(loader, "kotlin.collections.CollectionsKt__CollectionsKt") ?: return
            val list = collections.getDeclaredMethod("listOf", Array<Any>::class.java)
            HookRuntime.hookMethod(list, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (factoryDepth.get() == null || !enabled()) return
                    val values = param.args[0] as? Array<*> ?: return
                    val native = listOf("0.5", "0.75", "1.0", "1.25", "1.5", "2.0")
                    if (values.asList() != native) return
                    param.args[0] = (native + PlayerSpeedPolicy.label(PlayerSpeedPolicy.EXTRA_SPEED)).toTypedArray()
                    FeatureProbe.MENU.applied()
                    HookRuntime.log("PLAYER_SPEED_MENU native=3.0 settings=true")
                }
            })
            for (factory in factories) HookRuntime.hookMethod(factory, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    factoryDepth.set((factoryDepth.get() ?: 0) + 1)
                }
                override fun afterHookedMethod(param: MethodHookParam) {
                    val depth = factoryDepth.get() ?: return
                    if (depth == 1) factoryDepth.remove() else factoryDepth.set(depth - 1)
                }
            })
        }
    }

    private class TemporaryPlayback(private val settings: Supplier<Config>) {
        private val speedSources = Collections.synchronizedMap(WeakHashMap<Any, Field>())
        @Volatile private var active = WeakReference<Any>(null)
        private var lock: PlayerSpeedLockHook? = null

        fun install(dex: HostDex, types: List<Class<*>>) {
            val loader = dex.loader
            val entry = dex.method("player temporary speed") {
                matcher {
                    declaredClass("com.bilibili.player.tangram.basic.PlaySpeedManagerImpl")
                    paramTypes("float", "kotlin.coroutines.Continuation")
                    returnType("java.lang.Object")
                }
            }
            val change = entry.getMethodInstance(loader)
            val manager = change.declaringClass
            require(!Modifier.isStatic(change.modifiers))
            if (settings.get().b("PLAYER_LONG_PRESS_SPEED_LOCK")) {
                runCatching { FeatureAdapter.LOCK.install { PlayerSpeedLockHook(loader, manager, settings) } }.onSuccess { lock = it }
                    .onFailure { HookRuntime.log("PLAYER_LOCK_UNSUPPORTED: " + it) }
            }

            val streams = manager.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && it.type.name == "kotlinx.coroutines.flow.MutableStateFlow"
            }.onEach { it.isAccessible = true }
            for (constructor in manager.declaredConstructors) {
                HookRuntime.hookMethod(constructor, object : MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val instance = param.thisObject ?: return
                        lock?.managerCreated(instance)
                        val field = streams.singleOrNull { it.get(instance)?.let(::value) == null } ?: return
                        speedSources[instance] = field
                    }
                })
            }
            HookRuntime.hookMethod(change, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val instance = param.thisObject ?: return
                    val continuation = param.args[1] ?: return
                    val caller = continuation.javaClass.name
                    if (!caller.startsWith("com.bilibili.ship.theseus.") || !caller.contains("TripleSpeed")) return
                    val requested = configuredSpeed() ?: (param.args[0] as? Number)?.toFloat() ?: return
                    FullscreenGestureHook.nativeLongPressStarted()
                    active = WeakReference(instance)
                    param.args[0] = lock?.temporaryStarted(instance, requested, continuation) ?: requested
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val instance = active.get() ?: return
                    if (param.thisObject !== instance) return
                    val actual = actualSpeed(instance)
                    if (!param.hasThrowable() && actual != null && actual == configuredSpeed() && actual == param.args[0])
                        FeatureProbe.SPEED.applied()
                    HookRuntime.log("PLAYER_SPEED_TEMP actual=" + actual + " requested=" +
                        param.args[0] + " failed=" + param.hasThrowable())
                }
            })
            installLegacyHold(loader)
            FeatureAdapter.TIP.install {
                SpeedWidgets.onViewCreated(types) { _, widget ->
                    renderTip(widget)
                    widget.post { runCatching { renderTip(widget) }.onFailure { DiagnosticLogs.error("PLAYER_SPEED_TIP", it) } }
                }
            }
            HookRuntime.log("PLAYER_SPEED_READY temporary=" + change.name)
        }

        private fun configuredSpeed(): Float? {
            val options = settings.get()
            return if (options.b("PLAYER_LONG_PRESS_SPEED")) options.n("PLAYER_LONG_PRESS_SPEED_VALUE") / 100f else null
        }

        /** Older hosts also retain this speed in the gesture's continuation. */
        private fun installLegacyHold(loader: ClassLoader) {
            val name = "com.bilibili.ship.theseus.united.player.TripleSpeedService" +
                "\$runOldTripleSpeed\$1\$listener\$1\$onLongPress\$1"
            val continuation = load(loader, name) ?: return
            for (constructor in continuation.declaredConstructors) {
                val index = constructor.parameterTypes.indexOf(floatType)
                if (index < 0) continue
                HookRuntime.hookMethod(constructor, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        configuredSpeed()?.let { param.args[index] = it }
                    }
                })
            }
        }

        private fun value(flow: Any): Any? =
            flow.javaClass.getMethod("getValue").apply { isAccessible = true }.invoke(flow)

        private fun actualSpeed(manager: Any): Float? =
            (speedSources[manager]?.get(manager)?.let(::value) as? Number)?.toFloat()

        private fun renderTip(widget: View) {
            lock?.captureTipStyle(widget)
            if (lock?.ownsTip() == true) {
                widget.visibility = View.INVISIBLE
                return
            }
            if (lock != null) widget.visibility = View.VISIBLE
            if (!settings.get().b("PLAYER_SPEED_TIP")) return
            val speed = active.get()?.let(::actualSpeed)
            val caption = PlayerSpeedPolicy.tip(speed) ?: return
            val label = SpeedWidgets.caption(widget, nativeTip::matches) ?: return
            if (label.text.toString() == caption) return
            label.text = caption
            FeatureProbe.TIP.applied()
            HookRuntime.log("PLAYER_SPEED_TIP " + caption)
        }

        private val nativeTip = Regex("(?:[0-9.]+ )?倍速播放中")
    }

    private companion object {
        val floatType = Float::class.javaPrimitiveType
        fun load(loader: ClassLoader, name: String): Class<*>? =
            runCatching { Class.forName(name, false, loader) }.getOrNull()
    }
}
