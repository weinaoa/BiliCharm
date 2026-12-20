/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.*
import java.util.function.Consumer

/**

 * No legacy Xposed classes are used or packaged in the API 102 module.

 */
class HookRuntime {
    companion object {
        private var framework: XposedInterface? = null

        @JvmStatic @Synchronized fun initialize(api: XposedInterface) {
            if (((framework != null) && (framework !== api))) {
                throw IllegalStateException("Hook runtime already attached")
            }
            framework = api
        }

        @JvmStatic private fun api(): XposedInterface {
            if ((framework == null)) {
                throw IllegalStateException("Framework not attached")
            }
            return framework!!
        }

        @JvmStatic fun hookMethod(method: Executable, callback: MethodHook): MethodHook.Unhook {
            val framework = api()
            val adapter = FeatureAdapter.current()
            val report = Consumer<Throwable> { failure ->
                adapter?.failure("回调异常", failure)
                DiagnosticLogs.error("HOOK_ERROR", failure)
                framework.log(6, "BiliCharm", "Hook callback failed", failure)
            }
            val registration = try {
                framework.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        adapter?.callbacks?.incrementAndGet()
                        callback.intercept(chain, report)
                    }
            } catch (error: Throwable) {
                adapter?.failure("挂载失败", error)
                throw error
            }
            adapter?.attached?.incrementAndGet()
            return MethodHook.Unhook {
                registration.unhook()
                adapter?.attached?.decrementAndGet()
            }
        }

        @JvmStatic @Throws(Throwable::class)
        fun invokeOriginalMethod(method: Method, receiver: Any?, args: Array<out Any?>): Any? {
            try {
                return api().getInvoker(method).setType(XposedInterface.Invoker.Type.ORIGIN).invoke(receiver, *args)
            } catch (e: InvocationTargetException) {
                throw e.cause!!
            }
        }

        @JvmStatic fun log(message: String) {
            DiagnosticLogs.hook(message)
            api().log(4, "BiliCharm", message)
        }

        @JvmStatic fun deoptimize(method: Executable): Boolean = api().deoptimize(method)
    }
}
