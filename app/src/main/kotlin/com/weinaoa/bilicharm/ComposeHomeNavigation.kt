// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import java.lang.reflect.Method
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher

internal object HostHome {
    @Volatile var activity: Class<out Activity>? = null
        private set

    fun resolve(dex: HostDex) {
        activity = runCatching {
            dex.method("home tab intent") {
                searchPackages("tv.danmaku.bili")
                matcher {
                    name("onNewIntent"); paramTypes(android.content.Intent::class.java); returnType("void")
                    usingStrings("bottom_tab_name", "bottom_tab_id", "deeplink_splash_scheme")
                }
            }.getMethodInstance(dex.loader).declaringClass.asSubclass(Activity::class.java)
        }.onFailure { HookRuntime.log("HOME_ACTIVITY_UNSUPPORTED: $it") }.getOrNull()
    }

    fun matches(candidate: Activity) = activity?.isInstance(candidate) == true
}

internal fun Activity.composeTabView(root: View): View? {
    val tabId = resources.externalIdentifier("tab_host", "id", packageName)
    return root.findViewById<View>(tabId)?.takeIf(ComposeHomeHook::isTabView)
}

internal object ComposeHomeHook {
    private var tabViewType: Class<out View>? = null
    private var bottomInset: ComposeHostRuntime.FloatState? = null
    private var collapseFraction: ComposeHostRuntime.FloatState? = null

    fun setInset(dp: Float) { bottomInset?.update(dp, .01f) }
    fun collapse(value: Float) { collapseFraction?.update(value.coerceIn(0f, 1f)) }

    fun isTabView(view: View) = tabViewType?.isInstance(view) == true

    fun install(dex: HostDex): Boolean {
        val viewContent = dex.optionalMethod("Compose home tab window-aware view") {
            searchPackages("tv.danmaku.bili.home.components.bottomtab")
            matcher {
                paramTypes("androidx.compose.runtime.Composer", "int"); returnType("void")
                usingStrings(listOf("WindowAwareComposeView.Content (WindowAwareComposeView.kt:"), StringMatchType.Contains)
            }
        } ?: return false
        val viewType = viewContent.getClassInstance(dex.loader).asSubclass(View::class.java)
        val container = findRenderer(dex, 2, "<anonymous>") {
            declaredClass("androidx.compose.foundation.layout.BoxWithConstraintsKt")
            name("BoxWithConstraints")
        }
        val themedRow = findRenderer(dex, 3, "<anonymous>.<anonymous>") {
            declaredClass("androidx.compose.foundation.layout.RowKt")
            name("rowMeasurePolicy")
        }
        val height = dex.method("Compose home tab height modifier") {
            matcher { matchHeightModifier() }
        }.getMethodInstance(dex.loader)
        val host = ComposeHostRuntime(dex.loader)
        val motion = ComposeBarMotion(dex)
        val inlet = host.FloatState()
        val fraction = host.FloatState()
        val measurement = HomeMeasurement(host, motion, height)
        measurement.attach(container) { ComposeHomeMeasureScope.Container(inlet.read(), fraction.read()) }
        measurement.attach(themedRow) { ComposeHomeMeasureScope.Row(inlet.read()) }
        bottomInset = inlet
        collapseFraction = fraction
        tabViewType = viewType
        return true
    }

    private fun findRenderer(
        dex: HostDex,
        arity: Int,
        traceScope: String,
        layout: MethodMatcher.() -> Unit,
    ) = dex.method("Compose home tab renderer $traceScope") {
        val tabPackage = "tv.danmaku.bili.khome.widget.bottomtab"
        searchPackages(tabPackage)
        matcher {
            name("invoke"); paramTypes(List(arity) { "java.lang.Object" }); returnType("java.lang.Object")
            usingStrings(listOf("$tabPackage.HomeBottomTabContainer.$traceScope (HomeBottomTabContainer.kt:"), StringMatchType.StartsWith)
            addInvoke { matchHeightModifier() }
            addInvoke(layout)
        }
    }.getMethodInstance(dex.loader)

    private fun MethodMatcher.matchHeightModifier() {
        declaredClass("androidx.compose.foundation.layout.SizeKt")
        name("height-", StringMatchType.StartsWith)
        paramTypes("androidx.compose.ui.Modifier", "float"); returnType("androidx.compose.ui.Modifier")
    }

    private class HomeMeasurement(host: ComposeHostRuntime, motion: ComposeBarMotion, sized: Method) {
        private val render = ComposeRenderScope<ComposeHomeMeasureScope>()

        init {
            val foundation = "androidx.compose.foundation.layout"
            val measureRow = host.type("$foundation.RowKt").declaredMethods.single { it.name == "rowMeasurePolicy" }
            val finalize = host.type("androidx.compose.ui.ComposedModifierKt")
                .getMethod("materializeModifier", host.composer, host.modifier)

            HookRuntime.hookMethod(sized, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val frame = render.current() ?: return
                    val requested = p.args[1] as Float
                    p.args[1] = frame.size(requested)
                    frame.consumeCollapse()?.let { progress ->
                        p.args[0] = motion.apply(p.args.first(), progress)
                    }
                }
            })
            HookRuntime.hookMethod(measureRow, object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    if (p.result != null && !p.hasThrowable()) render.current()?.reachedRowBoundary()
                }
            })
            HookRuntime.hookMethod(finalize, object : MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val modifier = p.args.getOrNull(1) ?: return
                    val safeDp = render.current()?.claimSpacer() ?: return
                    p.args[1] = motion.reserveSpace(modifier, safeDp)
                }
            })
        }

        fun attach(method: Method, frame: () -> ComposeHomeMeasureScope) {
            HookRuntime.hookMethod(method, render.around { invocation ->
                val bounds = frame()
                val args = invocation.args
                args[args.lastIndex] = (args.last() as Int) or FORCE_COMPOSITION
                bounds
            })
        }
    }

    private const val FORCE_COMPOSITION = 1
}

internal class ComposeHomeNavigation(private val activity: Activity) {
    private data class Tab(val view: View, val root: View) {
        val avoidance = MainBottomAvoidance()
        val touchInset = NavigationTouchSafety.Reservation()
    }

    private var tab: Tab? = null

    fun bind(content: View): Boolean {
        if (!HostHome.matches(activity)) return false
        val view = activity.composeTabView(content) ?: return false
        val current = tab
        if (current?.view !== view || current.root !== content) {
            restore()
            tab = Tab(view, content)
        }
        return true
    }

    fun apply(inset: Int): Boolean {
        val bound = tab ?: return false
        val (view, root) = bound
        ComposeHomeHook.setInset(inset / activity.resources.displayMetrics.density)
        bound.touchInset.place(view, inset)
        val window = activity.window.decorView.height
        val changed = bound.avoidance.apply(view, root, window, inset)
        bound.avoidance.report(view, root, window, inset)
        return changed
    }

    fun restore() {
        val last = tab ?: return
        tab = null
        last.touchInset.release()
        last.avoidance.restore()
        ComposeHomeHook.setInset(0f)
    }
}
