package io.github.sadami3066.sora.data.log

import android.util.Log
import java.io.File

/**
 * 日志管道内核。
 *
 * 写入策略（绝不拖累主流程）：
 *  - 单写线程 + 有界队列（[queueCapacity]），满则丢最旧 DEBUG/INFO 并记 XHT-SYS-0001；
 *  - 同码限流：同（code|tag）10 秒窗口内只记首次+累计次数，窗口结束后的下一条
 *    事件前补发一条累计摘要；
 *  - 内存环保留最近 [ringCapacity] 条（崩溃时同步 dump，崩溃瞬间的日志不再丢）；
 *  - fail-safe：文件 sink 任何异常静默降级 logcat 并记 XHT-SYS-0002，绝不抛到业务层。
 *
 * 线程模型：submit 可在任意线程调用（推理热路径零同步 IO、零字符串拼接——
 * 序列化在写线程完成）；所有状态由 [lock] 保护。
 */
class LogPipeline(
    private val fileSink: JsonlFileSink?,
    private val queueCapacity: Int = DEFAULT_QUEUE_CAPACITY,
    private val ringCapacity: Int = DEFAULT_RING_CAPACITY,
    private val rateWindowMs: Long = RATE_WINDOW_MS,
    private val wakeTimeoutMs: Long = WAKE_TIMEOUT_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    // java.lang.Object 以暴露 wait/notifyAll（Kotlin 自身 Any 不暴露监控方法）
    private val lock = java.lang.Object()
    private val queue = ArrayDeque<LogEvent>()
    private val ring = ArrayDeque<LogEvent>()
    private val rateWindows = HashMap<String, RateWindow>()

    private var dropTotal: Long = 0
    private var running: Boolean = false
    private var writerThread: Thread? = null
    @Volatile private var internalFailureNoted: Boolean = false

    private class RateWindow(val firstAtMs: Long) {
        var suppressed: Int = 0
    }

    fun start() {
        synchronized(lock) {
            if (running) return
            running = true
            writerThread = Thread({ writeLoop() }, "applog-writer").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!running) return
            running = false
            lock.notifyAll()
        }
        writerThread?.join(2000)
        flushNow()
        writerThread = null
    }

    /**
     * 提交事件。事件内容应已完成脱敏；[suppressCounter] 为内部合成事件
     * （丢弃计数、限流摘要），跳过限流并避免计数递归。
     * 限流与写线程状态解耦：未启动时同样生效，仅唤醒动作依赖 running。
     */
    fun submit(event: LogEvent, suppressCounter: Boolean = false) {
        synchronized(lock) {
            val key = rateKey(event)
            var summary: LogEvent? = null
            if (!suppressCounter && key != null) {
                val existing = rateWindows[key]
                when {
                    existing == null -> rateWindows[key] = RateWindow(clock())
                    clock() - existing.firstAtMs < rateWindowMs -> {
                        // 同码窗口内：只计不记
                        existing.suppressed += 1
                        return
                    }
                    else -> {
                        if (existing.suppressed > 0) {
                            summary = LogEvent(
                                timestampMs = clock(),
                                level = event.level,
                                module = event.module,
                                code = event.code,
                                message = "同一事件在限流窗口内累计出现 ${existing.suppressed} 次（本条为累计摘要）",
                                args = mapOf("期间重复" to existing.suppressed.toString()),
                                traceId = event.traceId,
                                sourceTag = event.sourceTag,
                            )
                        }
                        rateWindows[key] = RateWindow(clock())
                    }
                }
                if (rateWindows.size > MAX_RATE_KEYS) rateWindows.clear()
            }
            summary?.let { emitOneLocked(it, suppressCounter = true) }
            emitOneLocked(event, suppressCounter = suppressCounter)
            if (running) lock.notifyAll()
        }
    }

    private fun emitOneLocked(event: LogEvent, suppressCounter: Boolean) {
        ringAddLocked(event)
        enqueueLocked(event, suppressCounter)
    }

    private fun rateKey(event: LogEvent): String? =
        if (event.sourceTag == null) event.code else "${event.code}|${event.sourceTag}"

    private fun ringAddLocked(event: LogEvent) {
        while (ring.size >= ringCapacity) ring.removeFirst()
        ring.addLast(event)
    }

    private fun enqueueLocked(event: LogEvent, suppressCounter: Boolean) {
        if (queue.size >= queueCapacity) {
            val victimIndex = queue.indexOfFirst { it.level == LogEvent.Level.DEBUG || it.level == LogEvent.Level.INFO }
            if (victimIndex >= 0) {
                queue.removeAt(victimIndex)
            } else {
                queue.removeFirst()
            }
            dropTotal += 1
            if (!suppressCounter) {
                val counter = LogEvent(
                    timestampMs = clock(),
                    level = LogEvent.Level.WARN,
                    module = LogEvent.Module.SYS,
                    code = "XHT-SYS-0001",
                    message = "日志队列溢出，已丢弃最旧低级别日志",
                    args = mapOf("累计丢弃" to dropTotal.toString()),
                )
                // 内部事件自身被丢弃时不再递归计数（丢弃的若是 counter 亦终止）
                if (queue.size < queueCapacity) queue.addLast(counter)
            }
        }
        queue.addLast(event)
    }

    private fun writeLoop() {
        val batch = ArrayList<LogEvent>(64)
        while (true) {
            synchronized(lock) {
                while (running && queue.isEmpty()) {
                    try {
                        lock.wait(wakeTimeoutMs)
                    } catch (_: InterruptedException) {
                        return
                    }
                }
                if (!running && queue.isEmpty()) return
                batch.clear()
                while (queue.isNotEmpty()) batch += queue.removeFirst()
            }
            writeBatch(batch)
        }
    }

    /** 测试与关停用：同步排空队列并落盘。 */
    fun flushNow() {
        val batch = ArrayList<LogEvent>(64)
        synchronized(lock) {
            while (queue.isNotEmpty()) batch += queue.removeFirst()
        }
        if (batch.isNotEmpty()) writeBatch(batch)
    }

    /** 崩溃兜底：同步把内存环（含未落盘事件）写入 [target]，绝不抛出。 */
    fun dumpSync(target: File) {
        try {
            val lines = synchronized(lock) { ring.map { it.toJsonLine() } }
            target.parentFile?.let { parent -> runCatching { parent.mkdirs() } }
            target.writeText(lines.joinToString("\n") + if (lines.isEmpty()) "" else "\n")
        } catch (_: Exception) {
            // 崩溃路径上无路可退，保持安静
        }
    }

    /** 内存环快照（测试/排查用，倒序为最新）。 */
    fun ringSnapshot(): List<LogEvent> = synchronized(lock) { ring.toList() }

    /** 文件 sink 是否已因主目录不可写切到兜底目录。 */
    fun usingFallbackDirectory(): Boolean = fileSink?.usingFallback() == true

    private fun writeBatch(batch: List<LogEvent>) {
        if (batch.isEmpty()) return
        val lines = batch.map { it.toJsonLine() }
        val ok = fileSink?.append(lines) ?: true
        if (!ok && !internalFailureNoted) {
            internalFailureNoted = true
            logcatDirect(
                LogEvent(
                    timestampMs = clock(),
                    level = LogEvent.Level.WARN,
                    module = LogEvent.Module.SYS,
                    code = "XHT-SYS-0002",
                    message = "日志文件写入失败，已静默降级 logcat",
                ),
            )
        }
        batch.forEach { logcatDirect(it) }
    }

    private fun logcatDirect(event: LogEvent) {
        runCatching {
            val tag = "AppLog.${event.module.name}"
            val text = buildString {
                append(event.code)
                append(' ')
                append(event.message)
                event.args.takeIf { it.isNotEmpty() }?.let { append(' ').append(it) }
            }
            when (event.level.androidPriority) {
                Log.ERROR -> Log.e(tag, text, null)
                Log.WARN -> Log.w(tag, text, null)
                Log.INFO -> Log.i(tag, text, null)
                else -> Log.d(tag, text, null)
            }
        }
    }

    companion object {
        const val DEFAULT_QUEUE_CAPACITY = 1000
        const val DEFAULT_RING_CAPACITY = 400
        const val RATE_WINDOW_MS = 10_000L
        const val WAKE_TIMEOUT_MS = 500L
        private const val MAX_RATE_KEYS = 512
    }
}
