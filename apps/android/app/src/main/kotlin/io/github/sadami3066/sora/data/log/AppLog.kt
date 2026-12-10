package io.github.sadami3066.sora.data.log

import io.github.sadami3066.sora.runtime.RuntimeLog
import io.github.sadami3066.sora.runtime.RuntimeLogSink
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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

    /**
     * 应用启动时调用（SoraApplication.onCreate 最先）。
     * [crashTailDir] 为崩溃报告目录（CrashLogStore 所在目录），崩溃 dump 落在其中。
     */
    fun init(
        logsDir: File,
        crashTailDir: File? = null,
        debug: Boolean = false,
    ) {
        if (pipeline != null) return
        debugEnabled = debug
        logsDirRef = logsDir
        crashDirRef = crashTailDir
        val sink = JsonlFileSink(logsDir, crashTailDir)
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

    /** 当前所有日志文件（logs/ 与 crash/），最近修改在前。 */
    fun logFiles(): List<File> = buildList {
        logsDirRef?.let { dir -> addAll(dir.listFiles().orEmpty()) }
        crashDirRef?.let { dir -> addAll(dir.listFiles().orEmpty()) }
    }.filter { it.isFile }.sortedByDescending { it.lastModified() }

    /**
     * 打包日志与崩溃文件为 zip 写入 [target]（先排空待写队列）。
     * 条目名带来源目录前缀：logs/…、crash/…。失败返回 false（不抛出）。
     */
    fun exportBundle(target: File): Boolean = runCatching {
        pipeline?.flushNow()
        val files = logFiles()
        if (files.isEmpty()) return false
        target.parentFile?.let { parent -> runCatching { parent.mkdirs() } }
        ZipOutputStream(FileOutputStream(target)).use { zip ->
            for (file in files) {
                val prefix = if (crashDirRef?.let { file.startsWith(it) } == true) "crash/" else "logs/"
                zip.putNextEntry(ZipEntry(prefix + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        true
    }.getOrDefault(false)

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
        runCatching { current.submit(event) }
    }
}

/** core 层 tag → 模块的启发式映射；未命中归 SYS。 */
private object ModuleMapper {
    private val rules = listOf(
        listOf("provider", "relay", "model") to LogEvent.Module.PVD,
        listOf("market") to LogEvent.Module.MKT,
        listOf("update") to LogEvent.Module.UPD,
        listOf("plugin") to LogEvent.Module.PLG,
        listOf("miniapp", "mini") to LogEvent.Module.MIA,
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
