package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.lang.reflect.*
import java.lang.ref.WeakReference
import java.util.*

/**

 * Adds a separate entry without replacing host or other modules' preferences.

 */
class BiliSettingsHook {
    companion object {
        private const val WIDE_PREFERENCES_FRAGMENT =
            "com.bilibili.app.preferences.fragment.WideBiliPreferencesFragment"

        private val windows: MutableMap<Activity, WeakReference<InAppSettings>> = WeakHashMap()

        @JvmStatic private fun open(context: Context) {
            var activity: Activity = HostActions.activity(context)
            var reference: WeakReference<InAppSettings>? = windows.get(activity)
            var existing: InAppSettings? = (if ((reference == null)) null else (reference)!!.get())
            if (((existing != null) && (existing)!!.isShowing())) {
                return
            }
            var settings: InAppSettings = InAppSettings(activity)
            windows.put(activity, WeakReference(settings))
            settings.show()
        }

        @JvmStatic @Throws(Exception::class)
        internal fun install(dex: HostDex) {
            val loader = dex.loader
            var preference: Class<*> = Class.forName("androidx.preference.Preference", false, loader)
            var group: Class<*> = Class.forName("androidx.preference.PreferenceGroup", false, loader)
            var listenerSetter: Method? = null
            for (m in preference.getMethods()) {

                if ((m.getName().equals("setOnPreferenceClickListener") && (m.getParameterCount() == 1))) {
                    listenerSetter = m
                }
            }
            if ((listenerSetter == null)) {
                throw NoSuchMethodException("preference listener")
            }
            var setter: Method = listenerSetter
            var installed: Int = 0
            for (wide in listOf(false, true)) {

                try {
                    val target = findPreferencesMethod(dex, wide)
                    HookRuntime.hookMethod(target, object : MethodHook() {
                        override fun afterHookedMethod(p: MethodHookParam) {
                            if (p.hasThrowable()) {
                                return
                            }
                            try {
                                var screen: Any? = Reflector.callMethod(p.thisObject, "getPreferenceScreen")
                                if ((screen == null)) {
                                    return
                                }
                                if ((group.getMethod("findPreference", CharSequence::class.java).invoke(screen, "bilicharm_entry") != null)) {
                                    return
                                }
                                var context: Context = (Reflector.callMethod(p.thisObject, "getContext") as Context)
                                if ((context == null)) {
                                    return
                                }
                                var entry: Any? = preference.getConstructor(Context::class.java).newInstance(context)
                                if (wide) {
                                    // Use the host's standalone card layout without inheriting its switch behavior.
                                    runCatching {
                                        val layout = context.resources.externalIdentifier(
                                            "bili_app_layout_corner_preference", "layout", context.packageName
                                        )
                                        check(layout != 0) { "Missing wide preference card" }
                                        preference.getMethod("setLayoutResource", Int::class.javaPrimitiveType!!)
                                            .invoke(entry, layout)
                                    }.onFailure { HookRuntime.log("SETTINGS_WIDE_CARD_UNAVAILABLE: $it") }
                                }
                                preference.getMethod("setKey", String::class.java).invoke(entry, "bilicharm_entry")
                                preference.getMethod("setTitle", CharSequence::class.java).invoke(entry, "BiliCharm")
                                preference.getMethod("setOrder", Int::class.javaPrimitiveType!!).invoke(entry, -100)
                                var listener: Class<*> = setter.getParameterTypes()[0]
                                setter.invoke(entry, Proxy.newProxyInstance(loader, arrayOf(listener), lambda@ { proxy, method, args -> if (method.getName().equals("onPreferenceClick")) {
                                        open(context)
                                        return@lambda true
                                    }
                                    if (method.getName().equals("hashCode")) {
                                        return@lambda System.identityHashCode(proxy)
                                    }
                                    if (method.getName().equals("equals")) {
                                        return@lambda (proxy === args[0])
                                    }
                                    if (method.getName().equals("toString")) {
                                        return@lambda "BiliCharmPreferenceClick"
                                    }
                                    return@lambda null }))
                                val add = group.getMethod("addPreference", preference)
                                // A titleless category provides the native scrolling gap above a wide card.
                                val parent = if (wide) runCatching {
                                    val category = loader.loadClass("androidx.preference.PreferenceCategory")
                                        .asSubclass(group).getConstructor(Context::class.java).newInstance(context)
                                    preference.getMethod("setOrder", Int::class.javaPrimitiveType!!).invoke(category, -100)
                                    check(add.invoke(screen, category) == true)
                                    category
                                }.onFailure { HookRuntime.log("SETTINGS_WIDE_GROUP_UNAVAILABLE: $it") }.getOrNull() else null
                                add.invoke(parent ?: screen, entry)
                                HookRuntime.log("[BiliCharm] SETTINGS_ENTRY_ADDED")
                            } catch (e: Throwable) {
                                HookRuntime.log(("[BiliCharm] SETTINGS_ENTRY_ERROR " + e))
                            }
                        }
                    })
                    installed++
                } catch (error: Exception) {
                    HookRuntime.log("SETTINGS_FRAGMENT_UNAVAILABLE wide=$wide $error")
                }
            }
            if ((installed == 0)) {
                throw ClassNotFoundException("Bili preferences fragment")
            }
        }

        private fun findPreferencesMethod(dex: HostDex, wide: Boolean): Method {
            val candidates = buildList {
                dex.each { reader ->
                    val matches = reader.findMethod("preferences $wide") {
                        searchPackages("com.bilibili.app.preferences")
                        matcher {
                            name("onCreatePreferences")
                            paramTypes(Bundle::class.java, String::class.java)
                            returnType("void")
                            if (wide) declaredClass(WIDE_PREFERENCES_FRAGMENT)
                            else usingStrings("user_agreement", "preferences.application_permissions")
                        }
                    }
                    // The wide screen can use the same preference keys as the phone screen.
                    addAll(matches.filter { match ->
                        (wide || match.className != WIDE_PREFERENCES_FRAGMENT) &&
                            match.invokes.any { call ->
                                call.name == "addPreferencesFromResource" &&
                                    call.paramTypeNames == listOf("int") && call.returnTypeName == "void"
                            }
                    })
                }
            }
            val target = candidates.singleOrNull()
                ?: throw NoSuchMethodException("preferences screen wide=$wide: ${candidates.size} validated candidates")
            return target.getMethodInstance(dex.loader)
        }

        @JvmStatic @Throws(Exception::class)
        internal fun installRoute(application: Application) {
            val loader = application.classLoader
            val launcher = application.packageManager.getLaunchIntentForPackage(application.packageName)?.component?.className
            var methods: MutableSet<Method> = HashSet()
            for (name in listOfNotNull(launcher, SettingsRoute.PREFERENCES)) {

                val type = runCatching { Class.forName(name, false, loader).asSubclass(Activity::class.java) }.getOrNull() ?: continue
                run {
                    var c: Class<*>? = type
                    while (((c != null) && Activity::class.java.isAssignableFrom(c))) {
                        for (method in c!!.getDeclaredMethods()) {

                            var parameters: Array<Class<*>> = method.getParameterTypes()
                            if ((((!method.getName().equals("onNewIntent") || (parameters.size < 1)) || (parameters[0] != Intent::class.java)) || !methods.add(method))) {
                                continue
                            }
                            HookRuntime.hookMethod(method, object : MethodHook() {
                                override fun afterHookedMethod(p: MethodHookParam) {
                                    var activity: Activity = (p.thisObject as Activity)
                                    var intent: Intent = (p.args[0] as Intent)
                                    if ((((intent != null) && SettingsRoute.ACTION.equals(intent.getAction())) && intent.getBooleanExtra(SettingsRoute.EXTRA, false))) {
                                        activity.setIntent(intent)
                                    }
                                }
                            })
                        }
                        c = c!!.getSuperclass()
                    }
                }
            }
            application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    if (!SettingsRoute.consume(activity.getIntent())) {
                        return
                    }
                    activity.getWindow().getDecorView().post(lambda@ { if ((activity.isFinishing() || activity.isDestroyed())) {
                            return@lambda
                        }
                        try {
                            if (SettingsRoute.PREFERENCES.equals(activity.javaClass.getName())) {
                                open(activity)
                            } else {
                                activity.startActivity(SettingsRoute.mark(Intent().setClassName(SettingsRoute.HOST, SettingsRoute.PREFERENCES)))
                            }
                            android.util.Log.i("BiliCharm", ("SETTINGS_ROUTE_OPENED " + activity.javaClass.getSimpleName()))
                        } catch (e: Throwable) {
                            HookRuntime.log(("[BiliCharm] SETTINGS_ROUTE_ERROR " + e.javaClass.getSimpleName()))
                        } })
                }
                override fun onActivityDestroyed(activity: Activity) {
                    windows.remove(activity)
                }
                override fun onActivityCreated(a: Activity, b: Bundle?) {

                }
                override fun onActivityStarted(a: Activity) {

                }
                override fun onActivityPaused(a: Activity) {

                }
                override fun onActivityStopped(a: Activity) {

                }
                override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {

                }
            })
        }
    }
}
