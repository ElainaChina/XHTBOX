package io.github.sadami3066.sora.data.log

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 结构化日志事件模型。
 * 骨架是数据不是字符串：code 是稳定主键（发布后永不修改），中文文案在 [LogCatalog]。
 */
data class LogEvent(
    val timestampMs: Long,
    val level: Level,
    val module: Module,
    val code: String,
    val message: String,
    val args: Map<String, String> = emptyMap(),
    val traceId: String? = null,
    val stack: String? = null,
    /** 来自 core 层 RuntimeLog 桥接的原有 tag，用于溯源与限流键。 */
    val sourceTag: String? = null,
) {
    enum class Level {
        FATAL,
        ERROR,
        WARN,
        INFO,
        DEBUG,
        ;

        val androidPriority: Int
            get() = when (this) {
                FATAL, ERROR -> android.util.Log.ERROR
                WARN -> android.util.Log.WARN
                INFO -> android.util.Log.INFO
                DEBUG -> android.util.Log.DEBUG
            }
    }

    /** 模块枚举：检索按 module 过滤，映射见 [Module.resolve]。 */
    enum class Module {
        ENG, // 引擎
        PVD, // 服务商
        NET, // 网络
        PLG, // 插件
        STO, // 存储
        UPD, // 更新
        MKT, // 市场
        UI,
        SYS, // 系统
        BOT, // 人格包 / Bot 管理
        ;

        companion object {
            fun resolve(raw: String): Module = entries.firstOrNull { it.name.equals(raw, true) } ?: SYS
        }
    }

    /** 单行 JSONL 序列化（不换行结尾，调用方负责拼接）。 */
    fun toJsonLine(): String = buildString {
        append('{')
        append("\"ts\":\"").append(escape(formatIso(timestampMs))).append('"')
        append(",\"tsMs\":").append(timestampMs)
        append(",\"level\":\"").append(level.name).append('"')
        append(",\"module\":\"").append(module.name).append('"')
        append(",\"code\":\"").append(escape(code)).append('"')
        append(",\"msg\":\"").append(escape(message)).append('"')
        if (args.isNotEmpty()) {
            append(",\"args\":{")
            append(args.entries.joinToString(",") { (k, v) -> "\"${escape(k)}\":\"${escape(v)}\"" })
            append('}')
        }
        traceId?.let { append(",\"traceId\":\"").append(escape(it)).append('"') }
        sourceTag?.let { append(",\"tag\":\"").append(escape(it)).append('"') }
        stack?.let {
            append(",\"stack\":\"")
            append(escape(it.take(MAX_STACK_CHARS)))
            append('"')
        }
        append('}')
    }

    companion object {
        private const val MAX_STACK_CHARS = 16 * 1024

        internal fun escape(raw: String): String = buildString(raw.length + 16) {
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '<' -> append("\\u003c")
                    '>' -> append("\\u003e")
                    '&' -> append("\\u0026")
                    else -> {
                        if (ch < ' ') {
                            append("\\u").append(String.format(Locale.US, "%04x", ch.code))
                        } else {
                            append(ch)
                        }
                    }
                }
            }
        }

        private fun formatIso(timestampMs: Long): String {
            val formatter = isoFormatter()
            return formatter.format(Date(timestampMs))
        }

        private val ISO_THREAD_LOCAL = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZZZZZ", Locale.US).apply {
                    timeZone = TimeZone.getDefault()
                }
        }

        internal fun isoFormatter(): SimpleDateFormat = ISO_THREAD_LOCAL.get()
            ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZZZZZ", Locale.US)
    }
}
