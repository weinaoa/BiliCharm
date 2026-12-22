// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.WeakHashMap

/** Only active during an uncached install. All state transitions and handoffs run on main. */
internal object StartupActivities : HookActivityLifecycle() {
    private enum class Phase { CREATED, STARTED, RESUMED }
    private val alive = WeakHashMap<Activity, Phase>()
    private val main = Handler(Looper.getMainLooper())

    fun begin(app: Application) = app.registerActivityLifecycleCallbacks(this)

    /** Catch up hooks that observe host methods instead of lifecycle callbacks. */
    fun onAlreadyResumed(action: (Activity) -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) return
        main.post {
            for ((activity, phase) in alive.toMap()) {
                if (phase != Phase.RESUMED || activity.isFinishing || activity.isDestroyed) continue
                runCatching { action(activity) }.onFailure { DiagnosticLogs.error("HOOK_ACTIVITY_ATTACH", it) }
            }
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) { alive[activity] = Phase.CREATED }
    override fun onActivityStarted(activity: Activity) { alive[activity] = Phase.STARTED }
    override fun onActivityResumed(activity: Activity) { alive[activity] = Phase.RESUMED }
    override fun onActivityPaused(activity: Activity) { alive[activity] = Phase.STARTED }
    override fun onActivityStopped(activity: Activity) { alive[activity] = Phase.CREATED }
    override fun onActivityDestroyed(activity: Activity) { alive.remove(activity) }

    fun finish(app: Application) {
        main.post {
            app.unregisterActivityLifecycleCallbacks(this)
            alive.clear()
        }
    }

    fun attach(app: Application, callback: Application.ActivityLifecycleCallbacks) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            app.registerActivityLifecycleCallbacks(callback)
            return
        }
        // Register and catch up in one main-loop turn. Never replay events to the host.
        main.post {
            app.registerActivityLifecycleCallbacks(callback)
            for ((activity, phase) in alive.toMap().entries.sortedBy { it.value }) {
                if (activity.isFinishing || activity.isDestroyed) continue
                runCatching {
                    callback.onActivityCreated(activity, null)
                    if (phase != Phase.CREATED) callback.onActivityStarted(activity)
                    if (phase == Phase.RESUMED) callback.onActivityResumed(activity)
                }.onFailure { DiagnosticLogs.error("HOOK_ACTIVITY_ATTACH", it) }
            }
        }
    }
}
