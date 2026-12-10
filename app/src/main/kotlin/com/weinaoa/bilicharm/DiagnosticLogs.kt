// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.widget.Toast
import java.lang.reflect.Method
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object DiagnosticLogs {
    private var nextRequestSlot = 0
    private const val BUFFER_SIZE = 256
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { task ->
        Thread(task, "BiliCharm log writer").apply { isDaemon = true }
    }
    private val buffer = ArrayBlockingQueue<String>(BUFFER_SIZE)
    private val overflow = AtomicInteger()
    private val writerRunning = AtomicBoolean()
    private val lastError = mutableMapOf<String, Long>()
    private val results = mutableSetOf<Method>()
    private data class Export(val content: String, val language: String)

    private val exports = WeakHashMap<Activity, MutableMap<Int, Export>>()
    @Volatile private var journal: DiagnosticJournal? = null
    @Volatile private var recording = true
    @Volatile private var writeError: String? = null
    private var metadata: () -> String = { "" }

    @Synchronized
    fun attach(app: Application, flags: () -> String) {
        val mainProcess = Build.VERSION.SDK_INT < 28 || app.packageName == Application.getProcessName()
        if (!mainProcess || journal != null) return
        val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
        metadata = {
            buildString {
                appendLine("Module ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Host $version")
                appendLine("Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine(flags())
            }
        }
        journal = DiagnosticJournal(app.filesDir.resolve("bili-tools-diagnostics"))
        record("SESSION", "start pid=${android.os.Process.myPid()} module=${BuildConfig.VERSION_NAME} host=$version")
    }

    fun record(category: String, detail: String) {
        if (!recording) return
        val timestamp = System.currentTimeMillis()
        val elapsed = SystemClock.uptimeMillis()
        val line = "$timestamp +$elapsed ${category.take(48)} ${DiagnosticJournal.clean(detail)}"
        if (!buffer.offer(line)) overflow.incrementAndGet()
        requestWrite()
    }

    fun hook(message: String) {
        val event = DiagnosticEvent.parse(message) ?: return
        record(event.category, event.message)
    }

    fun error(category: String, error: Throwable) {
        val time = SystemClock.uptimeMillis()
        // Only the thread that reserves this time slot writes the stack trace.
        synchronized(lastError) {
            val last = lastError[category]
            if (last != null && time - last < 2_000L) return
            lastError[category] = time
        }
        val frames = error.stackTrace.asSequence().take(6).joinToString(" <- ")
        record(category, "${error.javaClass.name} $frames")
    }

    private fun persist() {
        val file = journal ?: return
        val entries = ArrayList<String>(buffer.size)
        buffer.drainTo(entries, BUFFER_SIZE)
        var lost = overflow.getAndSet(0)
        var stored = 0
        try {
            if (lost != 0) {
                file.append("${System.currentTimeMillis()} DROPPED count=$lost")
                lost = 0
            }
            for (line in entries) {
                file.append(line)
                stored++
            }
        } catch (failure: Exception) {
            // Include unwritten records in the next successful report.
            overflow.addAndGet(lost + entries.size - stored)
            writeError = failure.javaClass.simpleName
        }
    }

    private fun requestWrite() {
        if (journal == null || !writerRunning.compareAndSet(false, true)) return
        io.execute {
            try {
                persist()
            } finally {
                writerRunning.set(false)
                // A producer can enqueue after the drain observes an empty queue.
                if (buffer.isNotEmpty()) requestWrite()
            }
        }
    }

    private fun readLog(activity: Activity, receive: (String) -> Unit) {
        io.execute {
            persist()
            val content = runCatching {
                buildString {
                    append(metadata())
                    appendLine("Journal (oldest first, 512 KiB total)")
                    append(journal?.snapshot().orEmpty())
                }
            }.getOrElse { "Unable to read local diagnostics (${it.javaClass.simpleName})" }
            main.post { if (!activity.isFinishing && !activity.isDestroyed) receive(content) }
        }
    }

    fun show(activity: Activity, language: String = "zh-CN") {
        val actions = linkedMapOf<String, () -> Unit>(
            "在日志中插入时间标记" to {
                record("USER_MARK", "timestamp recorded from diagnostics menu")
                toast(activity, language, "已记下当前时间")
            },
            "保存日志到文件" to { readLog(activity) { export(activity, Export(it, language)) } },
            "复制近期记录" to {
                readLog(activity) { content ->
                    val clip = ClipData.newPlainText("运行日志", DiagnosticJournal.clipboardExcerpt(content))
                    activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    toast(activity, language, "近期记录已复制")
                }
            },
            (if (recording) "暂停写入日志" else "恢复写入日志") to {
                recording = !recording
                toast(activity, language, if (recording) "正在记录" else "记录已暂停，下次启动后恢复")
            },
            "清空日志" to { confirmClear(activity, language) }
        ).entries.toList()
        SettingsDialogBuilder(activity, language).setTitle("运行日志")
            .setItems(actions.map { it.key }.toTypedArray()) { _, index ->
                actions[index].value()
            }.setNeutralButton("说明") { _, _ ->
                val description = buildString {
                    append("日志在本机轮换保存，重启后仍可查看，总容量上限为 512 KiB。")
                    appendLine()
                    append("记录范围限于模块运行、窗口和手势状态，不含账号信息、页面正文或视频内容。")
                    writeError?.let { append("\n最近写入失败：").append(it) }
                }
                SettingsDialogBuilder(activity, language).apply {
                    setTitle("运行日志说明")
                    setMessage(description)
                    setPositiveButton("关闭", null)
                }.show()
            }.setNegativeButton("关闭", null).show()
    }

    private fun confirmClear(activity: Activity, language: String) {
        SettingsDialogBuilder(activity, language).setMessage("删除本机已保存的日志？")
            .setPositiveButton("清空") { _, _ ->
                io.execute {
                    buffer.clear()
                    overflow.set(0)
                    val cleared = runCatching { journal?.clear() }.isSuccess
                    main.post { toast(activity, language, if (cleared) "本机日志已删除" else "日志未能删除，请再试一次") }
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun export(activity: Activity, item: Export) {
        val requests = exports.getOrPut(activity) { mutableMapOf() }
        // startActivityForResult accepts the low 16 bits. Track each picker separately so
        // a second export cannot consume the first document's text or result.
        val code = (0..255).firstNotNullOfOrNull {
            val candidate = 0x6c00 + nextRequestSlot
            nextRequestSlot = (nextRequestSlot + 1) and 0xff
            candidate.takeUnless(requests::containsKey)
        } ?: return
        try {
            receiveExportDestination(activity.javaClass)
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss"))
            val document = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_TITLE, "BiliCharm-$stamp.txt")
                type = "text/plain"
            }
            requests[code] = item
            activity.startActivityForResult(document, code)
        } catch (e: Exception) {
            requests.remove(code)
            toast(activity, item.language, "无法导出：${e.javaClass.simpleName}")
        }
    }

    private fun receiveExportDestination(activityType: Class<*>) {
        val callback = generateSequence(activityType) { it.superclass }
            .flatMap { it.declaredMethods.asSequence() }
            .first { method ->
                method.name == "onActivityResult" && method.returnType == Void.TYPE &&
                    method.parameterTypes.contentEquals(arrayOf(Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType, Intent::class.java))
            }
        if (callback in results) return
        HookRuntime.hookMethod(callback, object : MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                val owner = p.thisObject as? Activity ?: return
                val code = p.args.firstOrNull() as? Int ?: return
                val requests = exports[owner] ?: return
                val export = requests.remove(code) ?: return
                if (requests.isEmpty()) exports.remove(owner)
                p.setResult(null)
                if (p.args[1] == Activity.RESULT_OK) {
                    val destination = (p.args[2] as? Intent)?.data ?: return
                    saveDocument(owner, destination, export)
                }
            }
        })
        results += callback
    }

    private fun saveDocument(activity: Activity, destination: android.net.Uri, export: Export) {
        val resolver = activity.contentResolver
        io.execute {
            val result = runCatching {
                val fd = requireNotNull(resolver.openFileDescriptor(destination, "wt"))
                ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(export.content.encodeToByteArray()) }
            }
            val message = result.fold({ "日志文件已保存" }, { "导出失败：${it.javaClass.simpleName}" })
            main.post { if (!activity.isDestroyed) toast(activity, export.language, message) }
        }
    }

    fun destroyed(activity: Activity) { exports.remove(activity) }

    private fun toast(context: Context, language: String, message: String) {
        Toast.makeText(context, SettingsText.text(message, language), Toast.LENGTH_LONG).show()
    }
}
