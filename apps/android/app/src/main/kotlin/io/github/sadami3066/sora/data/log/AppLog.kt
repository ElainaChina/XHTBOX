package io.github.sadami3066.sora.data.log

import io.github.sadami3066.sora.BuildConfig
import io.github.sadami3066.sora.runtime.RuntimeLog
import io.github.sadami3066.sora.runtime.RuntimeLogSink
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 自有代码的统一日志入口（AppLog = 五级 + 结构化 Event；core 三级按字面映射
 * INFO/WARN/ERROR 流入）。FATAL/DEBUG 仅自有代码产生。
 *
 * 隐私：所有事件在进入管道前统一经 [Redactor] 脱敏；默认零上报。
 * fail-safe：任何内部异常静默降级 logcat，绝不抛到业务层。
 */
object AppLog {

    @Volatile private var pipeline: LogPipeline? = null
    @Volatile private var debugEnabled: Boolean = false
    @Volatile private var logsDirRef: File? = null
    @Volatile private var crashDirRef: File? = null
    @Volatile private var fallbackDirRef: File? = null
    @Volatile private var fallbackNoted: Boolean = false

    /**
     * 应用启动时调用（SoraApplication.onCreate 最先）。
     * [crashTailDir] 为崩溃报告目录（CrashLogStore 所在目录），崩溃 dump 落在其中。
     * [fallbackDir] 为落盘兜底目录：主目录不可写时自动切换，默认使用同级的 logs-fallback。
     */
    fun init(
        logsDir: File,
        crashTailDir: File? = null,
        debug: Boolean = false,
        fallbackDir: File = File(logsDir.parentFile ?: logsDir, "logs-fallback"),
    ) {
        if (pipeline != null) return
        debugEnabled = debug
        logsDirRef = logsDir
        crashDirRef = crashTailDir
        fallbackDirRef = fallbackDir
        val sink = JsonlFileSink(logsDir, crashTailDir, fallbackDir)
        val newPipeline = LogPipeline(sink)
        pipeline = newPipeline
        newPipeline.start()
        sink.enforceRetention()
    }

    fun setDebugEnabled(enabled: Boolean) {
        debugEnabled = enabled
    }

    /** 仅供单元测试复位单例状态。 */
    internal fun resetForTest() {
        runCatching { pipeline?.stop() }
        pipeline = null
        debugEnabled = false
        fallbackNoted = false
        RuntimeLog.setSink(null)
    }

    fun isDebugEnabled(): Boolean = debugEnabled

    // ── 五级 API（自有代码使用；code 从 LogCatalog 取稳定主键） ─────────

    fun fatal(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
        traceId: String? = null,
        throwable: Throwable? = null,
    ) = emit(LogEvent.Level.FATAL, module, code, message, args, traceId, throwable)

    fun error(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
        traceId: String? = null,
        throwable: Throwable? = null,
    ) = emit(LogEvent.Level.ERROR, module, code, message, args, traceId, throwable)

    fun warn(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
        traceId: String? = null,
        throwable: Throwable? = null,
    ) = emit(LogEvent.Level.WARN, module, code, message, args, traceId, throwable)

    fun info(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
        traceId: String? = null,
    ) = emit(LogEvent.Level.INFO, module, code, message, args, traceId, null)

    /** DEBUG 默认关闭；设置开关打开后生效（24h 自动过期由设置层控制）。 */
    fun debug(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
        traceId: String? = null,
    ) {
        if (debugEnabled) emit(LogEvent.Level.DEBUG, module, code, message, args, traceId, null)
    }

    /**
     * M3 埋点：用户行为/功能使用事件。
     * 与分析类日志不同，埋点**不参与同码 10 秒限流**（否则连续操作会被吞掉），
     * 但仍走脱敏、内存环、落盘与导出链路；默认零上报，仅本地留存。
     */
    fun track(
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String> = emptyMap(),
    ) = emit(LogEvent.Level.INFO, module, code, message, args, null, null, analytics = true)

    // ── traceId ──────────────────────────────────────────────────────

    fun newTraceId(): String = UUID.randomUUID().toString()

    // ── core 层桥接（RuntimeLogSink 注入点） ─────────────────────────

    /**
     * 把 core 层现有 logInfo/logWarn/logError（约 80 处/24 文件）收编进管道。
     * core 消息为英文技术原文，原样保留（不翻译），折叠为第二层。
     */
    fun installCoreSink() {
        RuntimeLog.setSink(
            object : RuntimeLogSink {
                override fun info(tag: String, message: String) {
                    bridge(LogEvent.Level.INFO, tag, message, null)
                }

                override fun warn(tag: String, message: String, error: Throwable?) {
                    bridge(LogEvent.Level.WARN, tag, message, error)
                }

                override fun error(tag: String, message: String, error: Throwable?) {
                    bridge(LogEvent.Level.ERROR, tag, message, error)
                }
            },
        )
    }

    private fun bridge(level: LogEvent.Level, tag: String, message: String, error: Throwable?) {
        emit(
            level = level,
            module = ModuleMapper.map(tag),
            code = when (level) {
                LogEvent.Level.ERROR -> "XHT-SYS-0403"
                LogEvent.Level.WARN -> "XHT-SYS-0402"
                else -> "XHT-SYS-0401"
            },
            message = message,
            args = emptyMap(),
            traceId = null,
            throwable = error,
            sourceTag = tag,
        )
    }

    // ── 崩溃链路（由 CrashReporter 调用） ────────────────────────────

    /** 未捕获异常：先入环再同步 dump，保证崩溃瞬间的日志不丢。 */
    fun onUncaught(thread: Thread?, error: Throwable, dumpTarget: File) {
        emit(
            level = LogEvent.Level.FATAL,
            module = LogEvent.Module.SYS,
            code = "XHT-SYS-0301",
            message = "未捕获异常：" + (error.message?.take(200) ?: error.javaClass.name),
            args = mapOf(
                "线程" to (thread?.name ?: "unknown"),
                "异常类" to error.javaClass.name,
            ),
            throwable = error,
        )
        pipeline?.flushNow()
        pipeline?.dumpSync(dumpTarget)
    }

    // ── 查看与导出（日志页 UI 使用） ─────────────────────────────────

    /** 内存环快照，最新在前。 */
    fun snapshot(): List<LogEvent> =
        pipeline?.ringSnapshot()?.reversed().orEmpty()

    /** 当前所有日志文件（logs/、兜底目录与 crash/），最近修改在前。 */
    fun logFiles(): List<File> = buildList {
        logsDirRef?.let { dir -> addAll(dir.listFiles().orEmpty()) }
        fallbackDirRef?.let { dir -> addAll(dir.listFiles().orEmpty()) }
        crashDirRef?.let { dir -> addAll(dir.listFiles().orEmpty()) }
    }.filter { it.isFile }.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }

    /**
     * 导出运维日志包为 zip（先排空待写队列）。
     *
     * M5 打磨：每个 JSONL 日志同时导出两份——
     *  - `*.jsonl` 原始结构化数据，供脚本/开发者检索；
     *  - `*.txt` 人类可读文本，供用户直接查看与粘贴反馈；
     * 崩溃记录保持原样，并附 `manifest.txt` 说明来源与版本。
     * 若磁盘尚无文件但内存环已有事件，则从内存环生成快照，避免“空包”。
     * 失败返回 false（不抛出）。
     */
    fun exportBundle(target: File): Boolean = runCatching {
        pipeline?.flushNow()
        val entries = buildList {
            logsDirRef?.let { dir -> addAll(dir.logEntries("logs")) }
            fallbackDirRef?.let { dir -> addAll(dir.logEntries("logs-fallback")) }
            crashDirRef?.let { dir -> addAll(dir.logEntries("crash")) }
        }.distinctBy { it.zipName }.sortedByDescending { it.file.lastModified() }

        val ring = pipeline?.ringSnapshot().orEmpty()
        if (entries.isEmpty() && ring.isEmpty()) {
            AppLog.warn(LogEvent.Module.SYS, "XHT-SYS-0503", "日志导出取消：无落盘文件且内存环为空")
            return false
        }

        target.parentFile?.let { parent -> runCatching { parent.mkdirs() } }
        ZipOutputStream(FileOutputStream(target)).use { zip ->
            if (entries.isEmpty()) {
                val jsonl = ring.joinToString("\n") { it.toJsonLine() } + "\n"
                val txt = ring.joinToString("\n", postfix = "\n") { it.toTextLine() }
                zip.writeEntry("logs/app-snapshot.jsonl", jsonl)
                zip.writeEntry("logs/app-snapshot.txt", txt)
            } else {
                for (entry in entries) {
                    zip.writeEntry(entry.zipName, entry.file.readText())
                    if (entry.zipName.endsWith(".jsonl") && !entry.zipName.startsWith("crash/")) {
                        zip.writeEntry(
                            entry.zipName.removeSuffix(".jsonl") + ".txt",
                            entry.file.readLines().filter { it.isNotBlank() }
                                .joinToString("\n", postfix = "\n") { jsonlToText(it) },
                        )
                    }
                }
            }
            zip.writeEntry("manifest.txt", manifestText(entries, ring.size))
        }
        true
    }.onFailure { error ->
        AppLog.error(
            LogEvent.Module.SYS,
            "XHT-SYS-0501",
            "日志导出失败",
            mapOf("目标" to target.name, "异常" to "${error.javaClass.simpleName}: ${error.message}"),
            throwable = error,
        )
    }.getOrDefault(false)

    private class LogEntry(val file: File, val zipName: String)

    private fun File.logEntries(prefix: String): List<LogEntry> =
        runCatching { listFiles().orEmpty().toList() }.getOrDefault(emptyList())
            .filter { it.isFile }
            .map { LogEntry(it, "$prefix/${it.name}") }

    private fun ZipOutputStream.writeEntry(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun manifestText(entries: List<LogEntry>, ringSize: Int): String = buildString {
        appendLine("# 小海兔 运维日志包")
        appendLine("应用版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("导出时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
        appendLine("导出文件：${entries.size} 个；内存环事件：$ringSize 条")
        appendLine("说明：同名 .txt 为 .jsonl 的可读版本，内容一致；crash/ 为崩溃现场。")
        appendLine()
        entries.forEach { appendLine("${it.zipName}\t${it.file.length()} bytes") }
    }

    /** JSONL → 人类可读单行；解析失败时原样返回，保证不丢信息。 */
    internal fun jsonlToText(line: String): String = runCatching {
        val obj = Json.parseToJsonElement(line).jsonObject
        val args = obj["args"]?.jsonObject
            ?.entries?.joinToString(" ") { (k, v) -> "$k=${v.jsonPrimitive.content}" }
            .orEmpty()
        buildString {
            append(obj["ts"]?.jsonPrimitive?.content ?: "")
            append(' ')
            append(obj["level"]?.jsonPrimitive?.content ?: "")
            append(' ')
            append('[').append(obj["module"]?.jsonPrimitive?.content ?: "").append(']')
            append(' ')
            append(obj["code"]?.jsonPrimitive?.content ?: "")
            append(' ')
            append(obj["msg"]?.jsonPrimitive?.content ?: "")
            if (args.isNotEmpty()) append(" {").append(args).append('}')
            obj["traceId"]?.jsonPrimitive?.content?.let { append(" trace=").append(it) }
        }
    }.getOrDefault(line)

    private fun LogEvent.toTextLine(): String = buildString {
        append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date(timestampMs)))
        append(' ').append(level.name)
        append(" [").append(module.name).append("] ")
        append(code).append(' ').append(message)
        if (args.isNotEmpty()) append(" {").append(args.entries.joinToString(" ") { "${it.key}=${it.value}" }).append('}')
        traceId?.let { append(" trace=").append(it) }
        stack?.let { append('\n').append(it) }
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    private fun emit(
        level: LogEvent.Level,
        module: LogEvent.Module,
        code: String,
        message: String,
        args: Map<String, String>,
        traceId: String? = null,
        throwable: Throwable? = null,
        sourceTag: String? = null,
        analytics: Boolean = false,
    ) {
        val current = pipeline ?: return
        val event = try {
            LogEvent(
                timestampMs = System.currentTimeMillis(),
                level = level,
                module = module,
                code = code,
                message = Redactor.redact(message),
                args = if (args.isEmpty()) emptyMap() else args.entries.associate { (k, v) -> k to Redactor.redact(v) },
                traceId = traceId,
                stack = throwable?.let { Redactor.redactThrowable(it) },
                sourceTag = sourceTag?.let { Redactor.redact(it) },
            )
        } catch (_: Exception) {
            return
        }
        runCatching { current.submit(event, suppressCounter = analytics) }
        if (!fallbackNoted && current.usingFallbackDirectory()) {
            fallbackNoted = true
            val fallbackEvent = LogEvent(
                timestampMs = System.currentTimeMillis(),
                level = LogEvent.Level.WARN,
                module = LogEvent.Module.SYS,
                code = "XHT-SYS-0004",
                message = "主日志目录不可写，已自动切换到兜底目录",
                args = mapOf("兜底目录" to (fallbackDirRef?.name ?: "logs-fallback")),
            )
            runCatching { current.submit(fallbackEvent, suppressCounter = true) }
        }
    }
}

/** core 层 tag → 模块的启发式映射；未命中归 SYS。 */
private object ModuleMapper {
    private val rules = listOf(
        listOf("provider", "relay", "model") to LogEvent.Module.PVD,
        listOf("market") to LogEvent.Module.MKT,
        listOf("update") to LogEvent.Module.UPD,
        listOf("plugin") to LogEvent.Module.PLG,
        listOf("engine", "llama", "iris") to LogEvent.Module.ENG,
        listOf("net", "http", "download", "okhttp") to LogEvent.Module.NET,
        listOf("storage", "store", "database", "memory", "dir") to LogEvent.Module.STO,
        listOf("ui", "screen", "compose") to LogEvent.Module.UI,
    )

    fun map(tag: String): LogEvent.Module {
        val lower = tag.lowercase()
        for ((keywords, module) in rules) {
            if (keywords.any { lower.contains(it) }) return module
        }
        return LogEvent.Module.SYS
    }
}
