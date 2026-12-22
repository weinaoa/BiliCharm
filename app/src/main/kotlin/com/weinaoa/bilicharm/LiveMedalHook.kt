package com.weinaoa.bilicharm

import android.app.*
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.os.*
import android.view.*
import android.widget.*
import java.util.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import androidx.core.view.isVisible
import androidx.core.net.toUri
import androidx.core.content.withStyledAttributes

/**

 * A small host-view entry; no background engagement, chat, heartbeat or overlay permission.

 */
class LiveMedalHook {
    private class Entry {
        lateinit var activity: Activity

        @JvmField val handler: Handler = Handler(Looper.getMainLooper())

        @JvmField var button: TextView? = null

        @JvmField var parent: ViewGroup? = null
        private var rank: LiveMedalRankRow? = null
        private var styledRank: LiveMedalRankRow? = null
        private var enabled = false
        private var drawer: View? = null
        private var observer: ViewTreeObserver? = null
        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            // Discover newly published Lynx chips before their first visible frame.
            // A newly added/sized entry needs one layout pass; draw the row and entry together.
            try { if (enabled) place() else true }
            catch (ignored: Throwable) { button?.visibility = View.GONE; true }
        }

        @JvmField var closed: Boolean = false
        @JvmField var refreshing: Boolean = false

        @JvmField var panel: AlertDialog? = null

        @JvmField var status: TextView? = null

        constructor(a: Activity) {
            activity = a
        }

        fun dp(value: Int): Int {
            return Math.round((value * activity.getResources().getDisplayMetrics().density))
        }

        @JvmField val update: Runnable = object : Runnable {
            override fun run() {
                if (closed) {
                    return
                }
                try {
                    val config = HostSettings.read(activity)
                    enabled = config.b("LIVE_MEDAL") && !LiveComponent.MEDAL.hidden(config)
                    if (config.b("LIVE_MEDAL") && !enabled) LiveComponent.MEDAL.applied()
                    if (enabled) observe() else removeUi()
                } catch (ignored: Throwable) {
                    if ((button != null)) {
                        (button)!!.setVisibility(View.GONE)
                    }
                }
                handler.postDelayed(this, 500)
            }
        }

        fun resume() {
            handler.removeCallbacks(update)
            update.run()
        }

        private fun observe() {
            if (observer?.isAlive == true) return
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
            observer = content.viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
            content.invalidate()
        }

        fun close() {
            closed = true
            handler.removeCallbacks(update)
            removeUi()
        }

        fun removeUi() {
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
            observer = null
            drawer = null
            rank = null
            styledRank = null
            if (((button != null) && (parent != null))) {
                (button?.parent as? ViewGroup)?.removeView(button)
            }
            button = null
            if ((panel != null)) {
                (panel)!!.dismiss()
            }
            panel = null
            status = null
        }

        private fun alignRank() {
            val target = rank ?: return
            val entry = button ?: return
            if (!target.row.isShown || !target.row.isAttachedToWindow ||
                LiveMoreDrawerHook.visible(drawer)) {
                entry.visibility = View.GONE
                return
            }
            val rect = target.position(entry.measuredWidth) ?: run {
                entry.visibility = View.GONE
                return
            }
            // Coordinates belong to the native rank header, never the activity's top layer.
            // In landscape the host already lays out the child after the cutout inset.
            entry.x = rect.left.toFloat()
            entry.y = rect.top.toFloat()
            entry.visibility = View.VISIBLE
            FeatureProbe.MEDAL.applied()
        }

        @Throws(Exception::class)
        fun place(): Boolean {
            val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return true
            drawer = LiveMoreDrawerHook.find(content)
            val target = LiveMedalRankRow.find(content) ?: run {
                rank = null
                button?.visibility = View.GONE
                return true
            }
            rank = target
            parent = target.host
            val entry = button ?: TextView(activity).apply {
                text = "☆ 点亮勋章"
                gravity = Gravity.CENTER
                setSingleLine(true)
                includeFontPadding = false
                contentDescription = "一键点亮当前直播间粉丝勋章"
                elevation = 0F
                visibility = View.GONE
                setOnClickListener { open() }
            }.also { button = it }
            if (!target.sameStyle(styledRank)) {
                entry.setTextSize(TypedValue.COMPLEX_UNIT_PX, target.paint.textSize)
                entry.setTextColor(target.paint.color)
                entry.typeface = target.paint.typeface
                entry.letterSpacing = target.paint.letterSpacing
                entry.setPadding(target.padding, 0, target.padding, 0)
                entry.background = GradientDrawable().apply {
                    setColor(target.color)
                    cornerRadius = target.radius
                }
                styledRank = target
            }
            val height = target.height
            if (entry.parent !== target.host) {
                (entry.parent as? ViewGroup)?.removeView(entry)
                target.host.addView(entry, RelativeLayout.LayoutParams(-2, height))
            } else if (entry.layoutParams.height != height) {
                entry.layoutParams = entry.layoutParams.apply { this.height = height }
            }
            entry.measure(View.MeasureSpec.makeMeasureSpec(target.row.width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            alignRank()
            // GONE children keep their layout flag until shown again; they must never hold
            // the native drawer, keyboard or landscape window's drawing hostage.
            if (entry.isVisible && entry.isLayoutRequested) {
                target.host.requestLayout()
                return false
            }
            return true
        }

        fun open() {
            if (((panel != null) && (panel)!!.isShowing())) {
                return
            }
            var id: Long = 0L
            var count: Int = 0
            try {
                var config: Config? = HostSettings.read(activity)
                if (!(config)!!.b("LIVE_MEDAL")) {
                    removeUi()
                    return
                }
                id = room(activity)
                count = (config)!!.n("LIVE_MEDAL_COUNT")
                if ((id <= 0)) {
                    throw Exception()
                }
            } catch (e: Throwable) {
                toast("未识别当前直播间，请等待加载完成后重试")
                return
            }
            var builder: AlertDialog.Builder = AlertDialog.Builder(activity)
            var dialogContext: android.content.Context = builder.getContext()
            var content: LinearLayout = LinearLayout(dialogContext)
            (content)!!.setPadding(dp(24), dp(8), dp(24), 0)
            var scroll: ScrollView = ScrollView(dialogContext)
            status = TextView(dialogContext)
            (status)!!.setTextSize(14F)
            dialogContext.withStyledAttributes(attrs = intArrayOf(android.R.attr.textColorPrimary)) {
                status!!.setTextColor(getColor(0, 0xff35343c.toInt()))
            }
            (status)!!.setText("正在检查当前直播间的勋章…")
            scroll.addView(status)
            (content)!!.addView(scroll, LinearLayout.LayoutParams(-1, dp(96)))
            panel = builder.setTitle("一键点亮粉丝勋章").setView(content).setNegativeButton("关闭", null).setNeutralButton("刷新直播间", null).setPositiveButton("点赞点亮", null).create()
            var dialog: AlertDialog? = panel
            (dialog)!!.show()
            (dialog)!!.getButton(-1).setEnabled(false)
            (dialog)!!.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(lambda@ { v -> if (busy.get()) {
                    toast("正在提交点赞请求，请稍候")
                    return@lambda
                }
                refresh(id) })
            var titleId: Int = activity.getResources().externalIdentifier("alertTitle", "id", "android")
            var title: View? = (if ((titleId == 0)) null else (dialog)!!.findViewById(titleId))
            if (title is TextView) {
                (status)!!.setTextColor(((title as TextView)).getTextColors())
            }
            val instructions = runCatching {
                injectedComposeContext(activity).getString(R.string.live_medal_ready, id, count)
            }.getOrElse {
                "直播间：$id\n点赞次数：$count\n\n点击下方按钮即可点赞点亮。"
            }
            network.execute(lambda@ { try {
                    var account: LiveMedalApi.Account = LiveMedalApi.account(activity)
                    var target: LiveMedalApi.Target = LiveMedalApi.prepare(account, id)
                    handler.post(lambda@ { if ((closed || !(dialog)!!.isShowing())) {
                            return@lambda
                        }
                        status!!.text = instructions
                        (dialog)!!.getButton(-1).setEnabled(true)
                        (dialog)!!.getButton(-1).setOnClickListener(lambda@ { v -> submit(dialog, target, count) }) })
                } catch (e: Throwable) {
                    handler.post(lambda@ { if ((!closed && (dialog)!!.isShowing())) {
                            (status)!!.setText(error(e))
                        } })
                } })
        }

        fun submit(dialog: AlertDialog, target: LiveMedalApi.Target, count: Int) {
            try {
                if (((room(activity) != target.room()) || !(HostSettings.read(activity))!!.b("LIVE_MEDAL"))) {
                    (status)!!.setText("直播间或设置已改变，请关闭后重新打开")
                    (dialog)!!.getButton(-1).setEnabled(false)
                    return
                }
            } catch (e: Throwable) {
                toast("无法确认当前直播间")
                return
            }
            if (((SystemClock.elapsedRealtime() - lastSubmission) < 10000)) {
                toast("请稍后再试，避免重复提交")
                return
            }
            if (!busy.compareAndSet(false, true)) {
                toast("正在处理，请稍候")
                return
            }
            (dialog)!!.getButton(-1).setEnabled(false)
            (dialog)!!.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false)
            (status)!!.setText("正在提交点赞请求…")
            lastSubmission = SystemClock.elapsedRealtime()
            network.execute(lambda@ { var result: String
                var success: Boolean = false
                try {
                    var account: LiveMedalApi.Account = LiveMedalApi.account(activity)
                    LiveMedalApi.like(account, target, count)
                    success = true
                    result = "点赞请求成功，可刷新直播间查看勋章状态。"
                } catch (e: Throwable) {
                    var cause: Throwable = unwrap(e)
                    result = error(cause)
                    if (cause is java.net.SocketTimeoutException) {
                        result += "\n请先查看勋章状态，避免重复提交。"
                    }
                } finally {
                    busy.set(false)
                }
                var message: String = result
                var completed: Boolean = success
                handler.post(lambda@ { if ((closed || !(dialog)!!.isShowing())) {
                        return@lambda
                    }
                    (status)!!.setText(message)
                    (dialog)!!.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true)
                    try {
                        var config: Config? = HostSettings.read(activity)
                        if ((((completed && (config)!!.b("LIVE_MEDAL")) && (config)!!.b("LIVE_MEDAL_AUTO_REFRESH")) && (room(activity) == target.room()))) {
                            (status)!!.setText("点赞请求成功，正在刷新直播间…")
                            handler.postDelayed(lambda@ { try {
                                    var latest: Config? = HostSettings.read(activity)
                                    if ((((!closed && (dialog)!!.isShowing()) && (latest)!!.b("LIVE_MEDAL")) && (latest)!!.b("LIVE_MEDAL_AUTO_REFRESH"))) {
                                        refresh(target.room())
                                    }
                                } catch (ignored: Exception) {

                                } }, 800)
                        }
                    } catch (ignored: Throwable) {

                    } }) })
        }

        fun refresh(expectedRoom: Long) {
            if ((((closed || refreshing) || activity.isFinishing()) || activity.isDestroyed())) {
                return
            }
            try {
                if (!(HostSettings.read(activity))!!.b("LIVE_MEDAL")) {
                    removeUi()
                    return
                }
                if ((room(activity) != expectedRoom)) {
                    toast("直播间已改变，请在当前直播间重新打开")
                    return
                }
                var intent: Intent = Intent(Intent.ACTION_VIEW, "bilibili://live/$expectedRoom".toUri()).setPackage(activity.getPackageName())
                activity.startActivity(intent)
                refreshing = true
                activity.finish()
                FeatureProbe.REFRESH.applied()
                HookRuntime.log("[BiliCharm] LIVE_ROOM_REFRESH")
            } catch (e: Throwable) {
                if ((status != null)) {
                    (status)!!.setText("刷新直播间失败，请稍后重试")
                }
                toast("刷新直播间失败，请稍后重试")
            }
        }

        fun toast(value: String) {
            Toast.makeText(activity, value, Toast.LENGTH_LONG).show()
        }

        fun unwrap(e: Throwable): Throwable {
            var e = e

            while (((e.cause != null) && ((e is java.lang.reflect.InvocationTargetException || e.javaClass.getName().contains("InvocationTargetError"))))) {
                e = e.cause!!
            }
            return e
        }

        fun error(e: Throwable): String {
            return (if (e is java.io.IOException) (e.message ?: "网络请求失败") else "无法读取直播间或账号信息，请稍后重试")
        }
    }

    companion object {
        private val entries: MutableMap<Activity, Entry> = WeakHashMap()

        private val network: ExecutorService = Executors.newSingleThreadExecutor(lambda@ { r -> Thread(r, "BiliCharm-medal") })

        private val busy: AtomicBoolean = AtomicBoolean()

        @Volatile private var lastSubmission: Long = 0L

        private var fallbackRoom: ((Activity) -> Long)? = null

        internal fun install(dex: HostDex) {
            fallbackRoom = runCatching { resolveRoomFallback(dex) }
                .onFailure { HookRuntime.log("LIVE_MEDAL_ROOM_FALLBACK_UNAVAILABLE: $it") }.getOrNull()
            LiveMedalApi.bind(dex)
            LiveMedalRankRow.bind(dex)
            val resume = dex.method("live room resume") {
                searchPackages("com.bilibili.bililive.room")
                matcher { name("onPostResume"); paramTypes(); returnType("void"); usingStrings("onPostResume(), hashCode = ", "LiveLog") }
            }.getMethodInstance(dex.loader)
            val activity = resume.declaringClass.asSubclass(Activity::class.java)
            fun attach(a: Activity) = entries.getOrPut(a) { Entry(a) }.resume()
            HookRuntime.hookMethod(resume, object : MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    attach(p.thisObject as Activity)
                }
            })
            for (method in arrayOf("onPause", "onDestroy")) {

                Reflector.findAndHookMethod(activity, method, object : MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        var entry: Entry? = entries.remove((p.thisObject as Activity))
                        if ((entry != null)) {
                            (entry)!!.close()
                        }
                    }
                })
            }
            StartupActivities.onAlreadyResumed { if (activity.isInstance(it) && it !in entries) attach(it) }
        }

        @JvmStatic @Throws(Exception::class)
        fun room(a: Activity): Long {
            var loader: ClassLoader = a.getClassLoader()
            val playerId = a.resources.externalIdentifier("player_biz_container", "id", a.packageName)
            val player = a.findViewById<View>(playerId)
            if (player != null && player.isShown) {
                val current = runCatching {
                    val model = loader.loadClass("com.bilibili.bililive.room.ui.roomv3.player.LiveRoomPlayerViewModel")
                    val field = player.javaClass.declaredFields.single { it.type == model }
                    field.isAccessible = true
                    (model.getMethod("getRoomId").invoke(field.get(player)) as Number).toLong()
                }.getOrNull()
                if (current != null && current > 0) return current
            }
            return fallbackRoom?.invoke(a) ?: throw IllegalStateException("直播间尚未加载")
        }

        private fun resolveRoomFallback(dex: HostDex): (Activity) -> Long {
            val root = dex.loader.loadClass("com.bilibili.bililive.room.ui.roomv3.base.viewmodel.LiveRoomRootViewModel")
            val basic = dex.method("live room data model") {
                matcher { name("<init>"); usingStrings("LiveRoomBasicViewModel_roomP1Status", "LiveRoomBasicViewModel") }
            }.className.let(dex.loader::loadClass)
            val factory = dex.method("live room view model factory") {
                searchPackages("com.bilibili.bililive.room.ui.roomv3.base.viewmodel")
                matcher {
                    paramTypes("androidx.lifecycle.ViewModelStoreOwner", "java.lang.Class",
                        "kotlin.jvm.functions.Function0", "int", "java.lang.Object")
                    returnType("androidx.lifecycle.ViewModel")
                }
            }.getMethodInstance(dex.loader).apply { isAccessible = true }
            require(java.lang.reflect.Modifier.isStatic(factory.modifiers))
            val stores = root.declaredFields.filter {
                Map::class.java.isAssignableFrom(it.type) && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            }.onEach { it.isAccessible = true }
            val data = basic.methods.single {
                it.parameterCount == 0 && it.returnType.name.startsWith("com.bilibili.bililive.room.ui.roomv3.base.roomdatastore.") &&
                    runCatching { it.returnType.getMethod("getRoomId") }.isSuccess
            }
            val roomId = data.returnType.getMethod("getRoomId")
            return { activity ->
                require(factory.parameterTypes[0].isInstance(activity))
                val viewModel = factory.invoke(null, activity, root, null, 2, null)
                val model = stores.mapNotNull { (it.get(viewModel) as? Map<*, *>)?.get(basic) }.distinct().singleOrNull()
                    ?: throw IllegalStateException("直播间尚未加载")
                (roomId.invoke(data.invoke(model)) as Number).toLong()
            }
        }
    }
}
