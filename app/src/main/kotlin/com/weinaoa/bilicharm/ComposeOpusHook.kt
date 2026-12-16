// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.compose.ui.graphics.Color
import java.util.WeakHashMap
import java.util.function.Supplier
import org.luckypray.dexkit.result.MethodData
import kotlin.math.roundToInt

internal class ComposeOpusHook(private val settings: Supplier<Config>) {
    private var docks: ComposeDockSessions? = null

    private data class Container(val immersive: Boolean, val hideBackground: Boolean, val floating: Boolean)
    private class BodyPadding(val original: Any, val bottom: Float?, val windowPage: View?,
                              val hideCatalog: Boolean, var catalogHeight: Float)

    fun handlesNavigation(activity: Activity): Boolean = docks?.attachedDock(activity) != null

    private class Layout(val session: ComposeDockSession, val fraction: Float, val inset: Int, val immersive: Boolean,
                         val floating: ComposeOpusFloatingDock?, val placement: Any?) {
        private var pendingPadding = true

        fun takePadding(): Boolean {
            val wasPending = pendingPadding
            pendingPadding = false
            return wasPending
        }
    }

    fun install(application: Application, dex: HostDex): Boolean {
        val loader = application.classLoader
        val entry = dex.optionalMethod("opus interaction bar") {
            searchPackages("kntr.app.following.opusDetail.ui.chrome")
            matcher {
                paramTypes(listOf(null, null, "kotlin.jvm.functions.Function1", "androidx.compose.ui.Modifier",
                    "int", "kotlin.jvm.functions.Function1", "androidx.compose.runtime.Composer", "int"))
                returnType("void")
                usingStrings("kntr.app.following.opusDetail.ui.chrome.OpusDetailBottomInteractionBar (")
            }
        } ?: return false

        val host = ComposeHostRuntime(loader)
        val floatingDocks = WeakHashMap<ComposeDockSession, ComposeOpusFloatingDock>()
        val placements = WeakHashMap<ComposeOpusFloatingDock, Any>()
        val catalogPending = WeakHashMap<ComposeDockSession, Long>()
        val session = ComposeDockSessions(host, settings, setOf(COMPOSE_VERTEX),
            synchronizeDock = { active ->
                if (Build.VERSION.SDK_INT >= 33) floatingDocks[active]?.let { dock ->
                    runCatching { dock.synchronize() }.onFailure {
                        dock.release()
                        CompatibilityDiagnostics.record("OPUS_FLOATING_BYPASS ${it.javaClass.simpleName}")
                    }
                }
                val deadline = catalogPending[active]
                if (deadline != null && deadline != 0L &&
                    (SystemClock.uptimeMillis() >= deadline ||
                        Build.VERSION.SDK_INT >= 33 && floatingDocks[active]?.hasPlacedDock == true)) {
                    catalogPending[active] = 0L
                    active.invalidateLayout()
                }
            },
            pauseDock = { active ->
                if (Build.VERSION.SDK_INT >= 33) floatingDocks[active]?.pause()
            },
            releaseDock = { active ->
                catalogPending.remove(active)
                if (Build.VERSION.SDK_INT >= 33) floatingDocks.remove(active)?.let { dock ->
                    placements.remove(dock)
                    dock.release()
                }
            },
            onCollapse = { active, fraction ->
                if (Build.VERSION.SDK_INT >= 33) floatingDocks[active]?.move(fraction)
            })
        val lists = ComposeLazyListBinding(host, dex)
        val motion = ComposeBarMotion(dex)
        val foundation = "androidx.compose.foundation.layout"
        val insetsType = host.type("$foundation.WindowInsets")
        val dimensions = Array(4) { Int::class.javaPrimitiveType!! }
        val createInsets = host.type("$foundation.WindowInsetsKt").getMethod("WindowInsets", *dimensions)
        val padding = host.type("$foundation.WindowInsetsPaddingKt").getMethod("windowInsetsPadding", host.modifier, insetsType)
        val navigationPadding = host.type("${foundation}.WindowInsetsPadding_androidKt").getMethod("navigationBarsPadding", host.modifier)
        val render = entry.getMethodInstance(loader)
        val readSelection = runCatching { resolveSelection(dex, render.parameterTypes.first()) }
            .onFailure { HookRuntime.log("OPUS_FLOATING_SELECTION_UNAVAILABLE: $it") }.getOrNull()
        val readAccent = if (readSelection != null) NativeDetailSelectionHook.accentReader(dex, host::local) else null
        val placement = if (Build.VERSION.SDK_INT >= 33) runCatching { ToolbarPlacement(host) }
            .onFailure { HookRuntime.log("OPUS_FLOATING_PLACEMENT_UNAVAILABLE: $it") }.getOrNull() else null

        val opus = "kntr.app.following.opusDetail.ui.component"
        val pager = host.type("$opus.OpusNestPagerKt\$OpusNestPager\$pagerNestedScroll\$1\$1")
        val listState = pager.declaredFields.single { it.type == lists.list }.apply { isAccessible = true }
        val constructor = pager.declaredConstructors.single { ctor ->
            val args = ctor.parameterTypes
            args.size == 4 && args[1] == lists.list && args[2].name == "androidx.compose.runtime.State" &&
                args[3].name == "androidx.compose.foundation.gestures.DefaultFlingBehavior"
        }
        val preScroll = pager.getDeclaredMethod("onPreScroll-OzD1aCk", Long::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        val layout = ComposeRenderScope<Layout>()
        val shell = ComposeRenderScope<Container>()
        val containerReady = runCatching {
            val caller = entry.callers.singleOrNull { candidate ->
                candidate.className.startsWith("kntr.app.following.opusDetail.ui.screen.") &&
                    candidate.name == "invoke" && candidate.paramTypeNames == listOf("java.lang.Object", "java.lang.Object") &&
                    candidate.invokes.any { it.name == navigationPadding.name && it.className == navigationPadding.declaringClass.name } &&
                    candidate.invokes.any { it.className == "androidx.compose.foundation.BackgroundKt" }
            } ?: return@runCatching false
            val fill = caller.invokes.single { it.className == "androidx.compose.foundation.BackgroundKt" }
                .getMethodInstance(loader)
            require(fill.parameterTypes.first() == host.modifier && fill.returnType == host.modifier)
            HookRuntime.hookMethod(caller.getMethodInstance(loader), shell.around { p ->
                val active = session.current ?: return@around null
                if (!active.eligible || active.keyboard || host.view(p.args[0])?.rootView !== active.window) return@around null
                active.observeLayout()
                val floating = Build.VERSION.SDK_INT >= 33 && floatingDocks[active]?.replacesNative == true
                val fraction = active.renderFraction(onlyEndpoints = true)
                p.args[1] = (p.args[1] as Int) or 1
                Container(active.immersive, floating || active.immersive && active.hideOnScroll && fraction >= .999f, floating)
            })
            HookRuntime.hookMethod(fill, object : MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (layout.current() == null && shell.current()?.hideBackground == true) param.setResult(param.args.first())
                }
            })
            runCatching {
                val divider = caller.invokes.single {
                    it.className == "androidx.compose.material3.DividerKt" && it.name.startsWith("HorizontalDivider-") &&
                        it.paramTypeNames == listOf(host.modifier.name, "float", "long", host.composer.name, "int", "int") &&
                        it.returnTypeName == "void"
                }.getMethodInstance(loader)
                HookRuntime.hookMethod(divider, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (layout.current() != null || shell.current()?.floating != true) return
                        // Keep the divider's Compose group and layout. Resolve the changed color again.
                        param.args[2] = Color.Transparent.value.toLong()
                        param.args[4] = (param.args[4] as Int) and (0b111 shl 7).inv()
                        param.args[5] = (param.args[5] as Int) and (1 shl 2).inv()
                    }
                })
            }.onFailure { HookRuntime.log("OPUS_FLOATING_DIVIDER_UNAVAILABLE: $it") }
            true
        }.onFailure { HookRuntime.log("OPUS_NAVIGATION_CONTAINER_UNAVAILABLE: $it") }.getOrDefault(false)
        fun floatingHeight(active: ComposeDockSession): Int =
            if (Build.VERSION.SDK_INT >= 33) floatingDocks[active]?.minimumHeight ?: 0 else 0
        val paddingValues = runCatching { HostPaddingValues(host) }
            .onFailure { HookRuntime.log("OPUS_NAVIGATION_PADDING_UNAVAILABLE: $it") }.getOrNull()
        val body = if (containerReady && paddingValues != null) runCatching { resolveBody(dex, paddingValues.type.name, host.composer.name) }
            .onFailure { HookRuntime.log("OPUS_BODY_PADDING_UNAVAILABLE: $it") }.getOrNull() else null
        var extendsBody = false
        val tailReady = containerReady && paddingValues != null && runCatching {
            installScrollTail(host, dex, session, lists, paddingValues) { active ->
                floatingHeight(active).takeIf { extendsBody } ?: 0
            }
        }.onFailure { HookRuntime.log("OPUS_NAVIGATION_SCROLL_TAIL_UNAVAILABLE: $it") }.getOrDefault(false)
        if (tailReady && body != null) {
            extendsBody = runCatching {
                val content = body.invokes.single { it.isOpusBody(paddingValues.type.name, host.composer.name) }
                val bodyPadding = content.invokes.single {
                    it.className == "$foundation.PaddingKt" && it.name == "padding" &&
                        it.paramTypeNames == listOf(host.modifier.name, paddingValues.type.name)
                }.getMethodInstance(loader)
                val bodyScope = ComposeRenderScope<BodyPadding>()
                // Compose can restart the screen content without invoking the Scaffold bridge.
                // Scope the padding override to the method that actually builds the modifier.
                HookRuntime.hookMethod(content.getMethodInstance(loader), bodyScope.around { param ->
                    val active = session.current ?: return@around null
                    val config = settings.get()
                    if (Build.VERSION.SDK_INT < 33 || placement == null || !active.eligible ||
                        !config.b("HOME_GLASS_BOTTOM_BAR")) return@around null
                    val flags = param.args.lastIndex
                    val view = host.view(param.args[flags - 1])?.takeIf { it.rootView === active.window } ?: return@around null
                    active.observeLayout()
                    if (active.keyboard) return@around null
                    val native = param.args[flags - 2]?.takeIf(paddingValues.type::isInstance) ?: return@around null
                    param.args[flags] = (param.args[flags] as Int) or 1
                    val density = active.activity.resources.displayMetrics.density
                    val bottom = if (floatingHeight(active) <= 0) null else if (active.immersive) 0f else active.inset / density
                    // Position the catalogue for the expanded dock from the first composition.
                    // The native Scaffold and the extended body reserve different amounts below it.
                    val planned = ComposeOpusFloatingDock.plannedHeight(active.window, config) / density
                    // Leave the transient native layout unpainted while the floating layer is being measured.
                    // A host that cannot bind a floating toolbar must still expose its catalogue.
                    val hideCatalog = catalogPending.getOrPut(active) { SystemClock.uptimeMillis() + 1200L } != 0L
                    BodyPadding(native, bottom, windowPage(view, active.window), hideCatalog, planned)
                })
                // Preserve Scaffold's padding object for all other controls.
                HookRuntime.hookMethod(bodyPadding, object : MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val request = bodyScope.current() ?: return
                        if (param.args[1] !== request.original) return
                        val bottom = request.bottom ?: return
                        param.args[1] = paddingValues.changeBottom(request.original) { bottom }
                    }
                })
                runCatching {
                    val calls = content.invokes
                    require(calls.any { it.className == "androidx.compose.ui.Alignment\$Companion" && it.name == "getBottomEnd" })
                    require(calls.any { it.paramTypeNames.contains("kntr.app.following.opusDetail.core.model.CatalogInitialTab") })
                    val edgePadding = calls.distinctBy { it.descriptor }.single {
                        it.className == "$foundation.PaddingKt" && it.name.startsWith("padding-") &&
                            it.name.endsWith("\$default") &&
                            it.paramTypeNames == listOf(host.modifier.name, "float", "float", "float", "float", "int", "java.lang.Object")
                    }.getMethodInstance(loader)
                    HookRuntime.hookMethod(edgePadding, object : MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val request = bodyScope.current() ?: return
                            // The catalogue column uses bottom-only padding in the detail body.
                            if (param.args[5] != 0b0111 || request.catalogHeight <= 0f || param.hasThrowable()) return
                            val modifier = param.result ?: return
                            val planned = request.catalogHeight
                            request.catalogHeight = 0f
                            // The Scaffold sets its bottom padding during measurement.
                            val positioned = motion.reserveSpace(modifier) {
                                val below = request.bottom ?: paddingValues.bottomOf(request.original)
                                // The fallback page can also hold navigation padding until
                                // the Compose toolbar claims the window's insets.
                                val windowPadding = request.windowPage?.let { page ->
                                    page.paddingBottom / page.resources.displayMetrics.density
                                } ?: 0f
                                (planned - below - windowPadding).coerceAtLeast(0f)
                            }
                            param.setResult(if (request.hideCatalog) placement?.transparent(positioned) ?: positioned else positioned)
                        }
                    })
                }.onFailure { HookRuntime.log("OPUS_FLOATING_CATALOG_UNAVAILABLE: $it") }
                true
            }.onFailure { HookRuntime.log("OPUS_BODY_PADDING_UNAVAILABLE: $it") }.getOrDefault(false)
        }
        fun recordPager(instance: Any?) {
            val active = session.current ?: return
            active.observePager(listState.get(instance))
        }

        HookRuntime.hookMethod(render, layout.around { p ->
            val active = session.current ?: return@around null
            val view = host.view(p.args[6])?.takeIf { it.rootView === active.window } ?: return@around null
            active.bindDock(view)
            active.observeLayout()
            p.args[7] = (p.args[7] as Int) or 1
            if (!active.eligible || active.keyboard) return@around null
            val config = settings.get()
            val floating = if (Build.VERSION.SDK_INT >= 33 && placement != null && config.b("HOME_GLASS_BOTTOM_BAR")) {
                floatingDocks[active]?.takeIf { it.source === view } ?: ComposeOpusFloatingDock(active, view, settings::get) {
                    if (floatingDocks[active]?.source === view) {
                        session.refreshDock(active)
                    }
                }.also {
                    floatingDocks.put(active, it)?.let { previous ->
                        placements.remove(previous)
                        previous.release()
                    }
                }
            } else null
            if (Build.VERSION.SDK_INT >= 33 && floating != null && readSelection != null) {
                floating.updateSelection(runCatching {
                    readSelection(p.args[0]!!).copy(accent = if (config.s("HOME_GLASS_COLOR_MODE") == "theme") {
                        readAccent?.invoke(p.args[6]!!)
                    } else null)
                }.onFailure { HookRuntime.log("OPUS_FLOATING_SELECTION_READ_FAILED: $it") }.getOrNull())
            }
            val observer = if (Build.VERSION.SDK_INT >= 33 && floating != null && placement != null) {
                placements.getOrPut(floating) { placement.callback(view, floating::placed) }
            } else null
            // The floating layer follows the gesture directly. The transparent
            // native strip only changes layout at the endpoints of that motion.
            val floatingLayout = Build.VERSION.SDK_INT >= 33 && floating?.replacesNative == true && extendsBody
            val fraction = active.renderFraction(onlyEndpoints = floatingLayout)
            Layout(active, fraction, active.inset, active.immersive, floating, observer)
        })
        HookRuntime.hookMethod(navigationPadding, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val request = layout.current()
                if (request == null) {
                    if (!p.hasThrowable() && shell.current()?.immersive == true) p.setResult(p.args.first())
                    return
                }
                if (p.hasThrowable() || !request.takePadding()) return
                val dock = request.session
                var modifier = p.result
                if (request.immersive) {
                    val bottomEdge = createInsets.invoke(null, 0, 0, 0, request.inset)
                    modifier = padding.invoke(null, p.args.first(), bottomEdge)
                }
                val floating = request.floating
                var minimumHeight = 0
                if (Build.VERSION.SDK_INT >= 33 && floating != null && placement != null) {
                    modifier = placement.observe(modifier, request.placement!!)
                    if (floating.replacesNative) {
                        minimumHeight = floating.minimumHeight
                        modifier = placement.transparent(modifier)
                    }
                }
                if (dock.hideOnScroll || minimumHeight > 0) {
                    modifier = motion.apply(modifier, if (dock.hideOnScroll) request.fraction else 0f,
                        if (request.immersive && tailReady) 0 else request.inset, minimumHeight, dock::measured)
                }
                CompatibilityDiagnostics.record("OPUS_NAVIGATION immersive=${request.immersive} inset=${request.inset} container=$containerReady tail=$tailReady body=$extendsBody")
                p.setResult(modifier)
            }
        })
        // Capture the page list before the first nested scroll is dispatched.
        HookRuntime.hookMethod(constructor, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.throwable == null) recordPager(p.thisObject)
            }
        })
        HookRuntime.hookMethod(preScroll, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                recordPager(p.thisObject)
            }
        })
        lists.track(session)
        session.install(application) { active, event ->
            active.touch(event, active::attachedDock, expandOutside = false)
        }
        docks = session
        return true
    }

    private fun resolveSelection(dex: HostDex, model: Class<*>): (Any) -> NativeActionSelection {
        val description = dex.method("opus toolbar state description") {
            matcher {
                declaredClass(model)
                name("toString")
                paramCount(0)
                returnType("java.lang.String")
                usingStrings("BottomTabState(isLiked=", ", isFavorited=")
            }
        }
        val fields = description.usingFields.filter {
            it.usingType.isRead() && it.field.className == model.name && it.field.typeName == "boolean"
        }.map { it.field.getFieldInstance(dex.loader).apply { isAccessible = true } }.distinct()
        val create = model.getDeclaredConstructor().apply { isAccessible = true }
        val markers = listOf("BottomTabState(isLiked=", ", isFavorited=")
        fun readMarker(probe: Any, marker: String): Boolean {
            val text = probe.toString().substringAfter(marker, "").substringBefore(',').substringBefore(')')
            return text.toBooleanStrict()
        }
        // Verify each field with an isolated default model. Live reads use the two verified fields directly.
        val baseline = create.newInstance()
        val probes = fields.associateWith { field ->
            create.newInstance().also { field.setBoolean(it, !field.getBoolean(it)) }
        }
        val (liked, favorited) = markers.map { marker ->
            probes.entries.single { (_, probe) -> readMarker(probe, marker) != readMarker(baseline, marker) }.key
        }
        require(liked != favorited)
        return { state -> NativeActionSelection(liked.getBoolean(state), favorited.getBoolean(state)) }
    }

    private fun resolveBody(dex: HostDex, paddingType: String, composerType: String): MethodData? {
        val matches = buildList {
            dex.each { reader ->
                addAll(reader.findMethod {
                    searchPackages("kntr.app.following.opusDetail.ui.screen")
                    matcher {
                        name("invoke")
                        paramTypes("java.lang.Object", "java.lang.Object", "java.lang.Object")
                        returnType("java.lang.Object")
                    }
                }.filter { candidate -> candidate.invokes.any { it.isOpusBody(paddingType, composerType) } })
            }
        }
        require(matches.size <= 1) { "Ambiguous Opus detail body: ${matches.size} candidates" }
        return matches.singleOrNull()
    }

    private fun windowPage(view: View, window: View): View? {
        val content = window.findViewById<View>(android.R.id.content) ?: return null
        var page = view
        while (true) {
            val parent = page.parent as? View ?: return null
            if (parent === content) return page
            page = parent
        }
    }

    private fun MethodData.isOpusBody(paddingType: String, composerType: String): Boolean =
        className == "kntr.app.following.opusDetail.ui.screen.OpusDetailScreenKt" &&
            paramTypeNames.takeLast(3) == listOf(paddingType, composerType, "int")

    private fun installScrollTail(host: ComposeHostRuntime, dex: HostDex, sessions: ComposeDockSessions,
                                  lists: ComposeLazyListBinding, paddingValues: HostPaddingValues,
                                  floatingHeight: (ComposeDockSession) -> Int): Boolean {
        val column = dex.optionalMethod("Opus lazy column") {
            matcher {
                declaredClass("androidx.compose.foundation.lazy.LazyDslKt")
                name("LazyColumn")
                paramTypes(listOf(host.modifier.name, lists.list.name, paddingValues.type.name, "boolean", null, null, null,
                    "boolean", null, "kotlin.jvm.functions.Function1", host.composer.name, "int", "int"))
                returnType("void")
            }
        }?.getMethodInstance(dex.loader) ?: return false
        HookRuntime.hookMethod(column, object : MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val active = sessions.current ?: return
                if (!active.eligible || active.keyboard || !active.observes(param.args[1])) return
                // Opus measures the pinned comment viewport inside the outer lazy list.
                // Padding both lists shortens that viewport by the entire dock height.
                if (active.isPager(param.args[1])) return
                if (host.view(param.args[10])?.rootView !== active.window) return
                // A direct jump to comments can compose the list before the dock is measured.
                active.observeLayout()
                val height = floatingHeight(active)
                if (height <= 0 && (!active.immersive || !active.hideOnScroll)) return
                val collapse = if (active.hideOnScroll) active.renderFraction(onlyEndpoints = height > 0) else 0f
                val safe = active.inset
                val pixels = if (height > 0) {
                    val covered = height * (1f - collapse) + safe * collapse
                    covered - if (active.immersive) 0 else safe
                } else safe * collapse
                val tail = pixels / active.activity.resources.displayMetrics.density
                if (tail <= 0f) return
                val defaultMask = param.args[12] as Int
                val native = param.args[2].takeUnless { defaultMask and 4 != 0 }
                param.args[2] = paddingValues.changeBottom(native) { it + tail }
                param.args[11] = (param.args[11] as Int) and (0b111 shl 7).inv()
                param.args[12] = defaultMask and 4.inv()
            }
        })
        return true
    }

    private class HostPaddingValues(host: ComposeHostRuntime) {
        val type = host.type("androidx.compose.foundation.layout.PaddingValues")
        private val methods = type.methods.associateBy { it.name }
        private val bottom = methods.values.single { it.name.startsWith("calculateBottomPadding") && it.parameterCount == 0 }

        fun bottomOf(native: Any): Float = bottom.invoke(native) as Float

        fun changeBottom(native: Any?, update: (Float) -> Float): Any =
            hostCallback(type, "BiliCharm Opus padding") { method, args ->
                val value = native?.let { methods.getValue(method).invoke(it, *args) as Float } ?: 0f
                if (method == bottom.name) update(value) else value
            }
    }

    private class ToolbarPlacement(host: ComposeHostRuntime) {
        private val function = host.type("kotlin.jvm.functions.Function1")
        private val coordinates = host.type("androidx.compose.ui.layout.LayoutCoordinates")
        private val rectangle = host.type("androidx.compose.ui.geometry.Rect")
        private val observe = host.type("androidx.compose.ui.layout.OnGloballyPositionedModifierKt")
            .getMethod("onGloballyPositioned", host.modifier, function)
        private val bounds = host.type("androidx.compose.ui.layout.LayoutCoordinatesKt")
            .getMethod("boundsInWindow", coordinates)
        private val edges = listOf("getLeft", "getTop", "getRight", "getBottom").map(rectangle::getMethod)
        private val alpha = host.type("androidx.compose.ui.draw.AlphaKt")
            .getMethod("alpha", host.modifier, Float::class.javaPrimitiveType)
        private val unit = host.type("kotlin.Unit").getField("INSTANCE").get(null)

        fun callback(view: View, place: (Rect) -> Unit): Any = hostCallback(function, "BiliCharm Opus toolbar") { _, args ->
            runCatching {
                val rect = bounds.invoke(null, args[0])
                val (left, top, right, bottom) = edges.map { (it.invoke(rect) as Float).roundToInt() }
                val screen = IntArray(2).also(view::getLocationOnScreen)
                val window = IntArray(2).also(view::getLocationInWindow)
                place(Rect(left, top, right, bottom).apply { offset(screen[0] - window[0], screen[1] - window[1]) })
            }.onFailure { CompatibilityDiagnostics.record("OPUS_FLOATING_BOUNDS_UNAVAILABLE ${it.javaClass.simpleName}") }
            unit
        }

        fun observe(modifier: Any?, callback: Any): Any? = observe.invoke(null, modifier, callback)
        fun transparent(modifier: Any?): Any? = alpha.invoke(null, modifier, 0f)
    }
}
