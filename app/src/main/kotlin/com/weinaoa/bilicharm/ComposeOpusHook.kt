// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import java.util.function.Supplier

internal class ComposeOpusHook(private val settings: Supplier<Config>) {
    private var docks: ComposeDockSessions? = null

    fun handlesNavigation(activity: Activity): Boolean = docks?.attachedDock(activity) != null

    private class Layout(val session: ComposeDockSession, val fraction: Float, val inset: Int, val immersive: Boolean) {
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
        val session = ComposeDockSessions(host, settings, setOf(COMPOSE_VERTEX))
        val lists = ComposeLazyListBinding(host, dex)
        val motion = ComposeBarMotion(dex)
        val foundation = "androidx.compose.foundation.layout"
        val insetsType = host.type("$foundation.WindowInsets")
        val dimensions = Array(4) { Int::class.javaPrimitiveType!! }
        val createInsets = host.type("$foundation.WindowInsetsKt").getMethod("WindowInsets", *dimensions)
        val padding = host.type("$foundation.WindowInsetsPaddingKt").getMethod("windowInsetsPadding", host.modifier, insetsType)
        val navigationPadding = host.type("${foundation}.WindowInsetsPadding_androidKt").getMethod("navigationBarsPadding", host.modifier)
        val render = entry.getMethodInstance(loader)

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
        fun recordPager(instance: Any?) {
            val active = session.current ?: return
            active.observeList(listState.get(instance))
        }

        HookRuntime.hookMethod(render, layout.around { p ->
            val active = session.current ?: return@around null
            val view = host.view(p.args[6])?.takeIf { it.rootView === active.window } ?: return@around null
            active.bindDock(view)
            val fraction = active.renderFraction()
            p.args[7] = (p.args[7] as Int) or 1
            if (active.eligible && !active.keyboard) Layout(active, fraction, active.inset, active.immersive) else null
        })
        HookRuntime.hookMethod(navigationPadding, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val request = layout.current() ?: return
                if (p.hasThrowable() || !request.takePadding()) return
                val dock = request.session
                var modifier = p.result
                if (request.immersive) {
                    val bottomEdge = createInsets.invoke(null, 0, 0, 0, request.inset)
                    modifier = padding.invoke(null, p.args.first(), bottomEdge)
                }
                if (dock.hideOnScroll) modifier = motion.apply(modifier, request.fraction, request.inset, dock::measured)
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
}
