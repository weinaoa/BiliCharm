package com.weinaoa.bilicharm

import android.app.Activity
import android.content.*
import android.os.*
import java.lang.reflect.Method
import java.util.*

class HostActions {
    fun interface DocumentResult {
        fun accept(request: Int, result: Int, data: Intent?)
    }

    companion object {
        private val documents: MutableMap<Activity, DocumentResult> = WeakHashMap()

        private val hooked: MutableSet<Method> = HashSet()

        private val BASE: Int = 0x5b10

        @JvmStatic fun activity(context: Context?): Activity {
            var context = context

            run {
                var i: Int = 0
                while (((i < 16) && (context != null))) {
                    if (context is Activity) {
                        return (context as Activity)
                    }
                    if (!(context is ContextWrapper)) {
                        break
                    }
                    context = ((context as ContextWrapper)).getBaseContext()
                    i++
                }
            }
            throw IllegalStateException("无法获取设置页面")
        }

        @JvmStatic @Throws(Exception::class)
        fun document(context: Context, intent: Intent, request: Int, result: DocumentResult) {
            var a: Activity = activity(context)
            var type: Class<*>? = a.javaClass
            var method: Method? = null
            while ((type != null)) {
                try {
                    method = type.getDeclaredMethod("onActivityResult", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Intent::class.java)
                    break
                } catch (e: NoSuchMethodException) {
                    type = type.getSuperclass()
                }
            }
            if ((method == null)) {
                throw NoSuchMethodException("onActivityResult")
            }
            if (hooked.add(method)) {
                HookRuntime.hookMethod(method, object : MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        var code: Int = (p.args[0] as Int)
                        if ((code and 0xffff) == BASE + 12) android.util.Log.i("BiliCharmSettings",
                            "save result code=$code receiver=${p.thisObject?.javaClass?.name} registered=${documents.containsKey(p.thisObject as Activity)}")
                        if (code !in (BASE + 10)..(BASE + 12)) {
                            return
                        }
                        var callback: DocumentResult? = documents.remove((p.thisObject as Activity))
                        if ((callback == null)) {
                            return
                        }
                        p.setResult(null)
                        (callback)!!.accept((code - BASE), (p.args[1] as Int), (p.args[2] as? Intent))
                    }
                })
            }
            documents.put(a, result)
            try {
                if (request == 12) android.util.Log.i("BiliCharmSettings", "save handoff receiver=${a.javaClass.name} method=${method.declaringClass.name}")
                a.startActivityForResult(intent, (BASE + request))
            } catch (e: Exception) {
                documents.remove(a)
                throw e
            }
        }

        @JvmStatic @Throws(Exception::class)
        fun restart(context: Context) {
            var a: Activity = activity(context)
            var launch: Intent? = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName())
            if ((launch == null)) {
                throw IllegalStateException("找不到 B 站启动入口")
            }
            a.finishAffinity()
            a.startActivity(launch)
            System.exit(0)
        }
    }
}
