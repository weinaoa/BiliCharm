package com.weinaoa.bilicharm.checks

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout

/** Exercises the installed module's source selection with real Android view trees. */
class DetailBackdropChecks : Instrumentation() {
    private var checks = 0

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val flags = Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
            val loader = context.createPackageContext("com.weinaoa.bilicharm", flags).classLoader
            val type = loader.loadClass("com.weinaoa.bilicharm.DetailBackdropSource")
            val selector = type.getField("INSTANCE").get(null)
            val find = type.getMethod("find", View::class.java, View::class.java)
            var error: Throwable? = null
            runOnMainSync {
                error = runCatching {
                    val bar = View(context)
                    val comments = FrameLayout(context).apply { addView(bar) }
                    val page = FrameLayout(context).apply { addView(comments) }
                    val window = FrameLayout(context).apply { addView(page) }

                    verify(find.invoke(selector, bar, window) === page, "Only the native sibling subtree is retained")
                    window.addView(FrameLayout(context))
                    verify(find.invoke(selector, bar, window) === page, "Injected sibling chrome never enters the source")
                    verify(find.invoke(selector, bar, comments) == null, "The overlay boundary itself cannot be retained")

                    val player = SurfaceView(context)
                    window.addView(player)
                    verify(find.invoke(selector, bar, window) === page, "A sibling player cannot enter the retained display list")
                    player.visibility = View.GONE
                    verify(find.invoke(selector, bar, window) === page, "A hidden player must also remain excluded")

                    val lazySurface = SurfaceView(context)
                    page.addView(lazySurface)
                    verify(find.invoke(selector, bar, window) === comments, "Lazy surface insertion narrows the source")
                    page.removeView(lazySurface)
                    window.removeView(player)

                    val texture = TextureView(context)
                    page.addView(texture)
                    verify(find.invoke(selector, bar, window) === page, "TextureView belongs to the native window display list")
                    val coveringSurface = SurfaceView(context)
                    comments.addView(coveringSurface)
                    verify(find.invoke(selector, bar, window) == null, "No safe subtree fails closed")
                    comments.removeView(coveringSurface)
                    page.removeView(texture)
                    verify(find.invoke(selector, bar, window) === page, "Removing media restores the native sibling subtree")
                    comments.removeView(bar)
                    verify(find.invoke(selector, bar, window) == null, "Detached controls have no capture source")
                }.exceptionOrNull()
            }
            error?.let { throw it }
            result.putString("result", "PASS $checks installed-APK backdrop checks")
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            result.putString("error", Log.getStackTraceString(failure))
            finish(1, result)
        }
    }

    private fun verify(condition: Boolean, reason: String) {
        checks++
        if (!condition) throw AssertionError(reason)
    }
}
