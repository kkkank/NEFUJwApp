package com.lindajw.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 进程级 logcat 捕获与闪退堆栈记录，滚动写入应用私有目录。 */
object AppLog {

    const val MAX_LINES = 5000
    private const val MAX_FILE_BYTES = 2L * 1024 * 1024
    private const val FLUSH_INTERVAL_MS = 200L
    private const val MAX_PENDING = 3000
    private const val FILE_FLUSH_LINES = 40

    /** 供界面展示的日志行（仅主线程读写）。 */
    val lines = mutableStateListOf<String>()

    var capturing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<String>()
    private val lock = Any()
    private var flushScheduled = false
    @Volatile
    private var running = false
    private var process: Process? = null
    private var readerThread: Thread? = null
    private var logDir: File? = null
    private var writer: BufferedWriter? = null
    private var writtenBytes = 0L
    private var linesSinceFlush = 0
    private var initialized = false
    private var enabled = true

    /** 在 Application.onCreate 中调用：安装闪退记录、载入历史日志并开始捕获。 */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val dir = File(context.applicationContext.filesDir, "logs").apply { mkdirs() }
        logDir = dir
        installCrashHandler()
        loadHistory(dir)
        setEnabled(AppSettings.captureLogEnabled.value)
    }

    /** 设置页开关控制是否捕获与落盘日志。 */
    fun setEnabled(on: Boolean) {
        enabled = on
        if (on) {
            if (initialized) start()
        } else {
            stop()
        }
    }

    /** 开始捕获当前应用进程日志；已在捕获时忽略。 */
    fun start() {
        if (running || !enabled) return
        error = null
        running = true
        main.post { capturing = true }
        val dir = logDir
        val pid = android.os.Process.myPid()
        val thread = Thread {
            var proc: Process? = null
            try {
                synchronized(lock) { if (writer == null) openWriterLocked(dir) }
                proc = ProcessBuilder(
                    "logcat", "-v", "threadtime", "--pid=$pid", "-T", "200"
                ).redirectErrorStream(true).start()
                process = proc
                proc.inputStream.bufferedReader().use { reader ->
                    while (running) {
                        val line = reader.readLine() ?: break
                        enqueue(line)
                        appendFileLine(line)
                        linesSinceFlush++
                        if (linesSinceFlush >= FILE_FLUSH_LINES) {
                            linesSinceFlush = 0
                            flushWriter()
                        }
                    }
                }
            } catch (e: Exception) {
                if (running) {
                    main.post {
                        error = "日志捕获启动失败：${e.message ?: "未知错误"}"
                        capturing = false
                    }
                }
            } finally {
                runCatching { proc?.destroy() }
                synchronized(lock) {
                    runCatching { writer?.flush(); writer?.close() }
                    writer = null
                }
                if (running) {
                    running = false
                    main.post { capturing = false }
                }
            }
        }
        thread.isDaemon = true
        readerThread = thread
        thread.start()
    }

    /** 暂停捕获（再次 start 可继续），保留已捕获内容与磁盘日志。 */
    fun stop() {
        if (!running) return
        running = false
        synchronized(lock) {
            runCatching { writer?.flush() }
        }
        runCatching { process?.destroy() }
        process = null
        runCatching { readerThread?.interrupt() }
        readerThread = null
        flushPending()
        capturing = false
    }

    /** 清空内存日志与磁盘历史日志。 */
    fun clear() {
        synchronized(lock) {
            pending.clear()
            runCatching { writer?.close() }
            writer = null
            writtenBytes = 0L
            logDir?.let { dir ->
                runCatching { File(dir, "app.log").delete() }
                runCatching { File(dir, "app.log.1").delete() }
            }
        }
        lines.clear()
        error = null
    }

    private fun openWriterLocked(dir: File?): BufferedWriter? {
        if (dir == null) return null
        val file = File(dir, "app.log")
        writtenBytes = if (file.exists()) file.length() else 0L
        val w = BufferedWriter(
            OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8),
            8192
        )
        writer = w
        return w
    }

    private fun rotateLocked(dir: File?) {
        if (dir == null) return
        runCatching { writer?.flush(); writer?.close() }
        writer = null
        val current = File(dir, "app.log")
        val backup = File(dir, "app.log.1")
        runCatching { if (backup.exists()) backup.delete() }
        runCatching { current.renameTo(backup) }
        writtenBytes = 0L
        openWriterLocked(dir)
    }

    private fun appendFileLine(line: String) {
        synchronized(lock) {
            try {
                if (writtenBytes >= MAX_FILE_BYTES) rotateLocked(logDir)
                val w = writer ?: openWriterLocked(logDir) ?: return
                w.write(line)
                w.newLine()
                writtenBytes += line.toByteArray(Charsets.UTF_8).size + 1
            } catch (_: Exception) {
            }
        }
    }

    private fun flushWriter() {
        synchronized(lock) {
            runCatching { writer?.flush() }
        }
    }

    private fun loadHistory(dir: File) {
        try {
            val history = ArrayList<String>()
            listOf(File(dir, "app.log.1"), File(dir, "app.log")).forEach { f ->
                if (f.exists()) {
                    f.bufferedReader().useLines { seq ->
                        seq.forEach { history.add(it) }
                    }
                }
            }
            if (history.isEmpty()) return
            val tail = history.takeLast(MAX_LINES - 1)
            lines.addAll(tail)
            val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date())
            lines.add("===== 应用启动 $stamp pid=${android.os.Process.myPid()} =====")
        } catch (_: Exception) {
        }
    }

    /** 未捕获异常时同步写入闪退堆栈并落盘，随后交回系统默认处理。 */
    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                PrintWriter(sw).use { throwable.printStackTrace(it) }
                val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.CHINA).format(Date())
                synchronized(lock) {
                    try {
                        val w = writer ?: openWriterLocked(logDir)
                        if (w != null) {
                            w.write("$stamp FATAL EXCEPTION thread=${thread.name}")
                            w.newLine()
                            w.write(sw.toString().trimEnd())
                            w.newLine()
                            w.flush()
                        }
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private fun enqueue(line: String) {
        val schedule: Boolean
        synchronized(lock) {
            pending.addLast(line)
            while (pending.size > MAX_PENDING) pending.removeFirst()
            schedule = !flushScheduled
            if (schedule) flushScheduled = true
        }
        if (schedule) main.postDelayed({ flushPending() }, FLUSH_INTERVAL_MS)
    }

    private fun flushPending() {
        val batch: List<String>
        synchronized(lock) {
            flushScheduled = false
            if (pending.isEmpty()) return
            batch = pending.toList()
            pending.clear()
        }
        lines.addAll(batch)
        val overflow = lines.size - MAX_LINES
        if (overflow > 0) {
            lines.removeRange(0, overflow)
        }
    }

    /** 记录关键流程日志，不含账号密码。 */
    fun event(tag: String = "NEFUJwApp", message: String) {
        Log.i(tag, message)
    }
}
