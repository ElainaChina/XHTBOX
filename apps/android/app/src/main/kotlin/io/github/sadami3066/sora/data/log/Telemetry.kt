package io.github.sadami3066.sora.data.log

/**
 * 功能二 M3：本地埋点。
 *
 * 只记录“用户做了什么/功能是否被使用”，不含聊天内容、模型名以外的隐私数据；
 * 默认零上报，事件随日志一起落盘、随运维日志包导出。错误码是稳定主键，
 * 文案统一维护在 [LogCatalog]，因此埋点也可被日志页按 code 检索。
 */
object Telemetry {

    enum class Event(
        val code: String,
        val module: LogEvent.Module,
        val label: String,
    ) {
        CHAT_SEND("XHT-USE-0101", LogEvent.Module.UI, "发送聊天消息"),

        MODEL_MANAGER_OPEN("XHT-USE-0201", LogEvent.Module.ENG, "打开模型管理"),
        MODEL_DOWNLOAD_START("XHT-USE-0202", LogEvent.Module.ENG, "开始下载模型"),
        MODEL_DOWNLOAD_DONE("XHT-USE-0203", LogEvent.Module.ENG, "模型下载完成"),
        MODEL_DOWNLOAD_FAIL("XHT-USE-0204", LogEvent.Module.ENG, "模型下载失败"),
        MODEL_DOWNLOAD_CANCEL("XHT-USE-0205", LogEvent.Module.ENG, "取消模型下载"),
        MODEL_DELETE("XHT-USE-0206", LogEvent.Module.ENG, "删除本地模型"),

        MODEL_LOAD_START("XHT-USE-0301", LogEvent.Module.ENG, "开始加载本地模型"),
        MODEL_LOAD_DONE("XHT-USE-0302", LogEvent.Module.ENG, "本地模型加载完成"),
        MODEL_LOAD_FAIL("XHT-USE-0303", LogEvent.Module.ENG, "本地模型加载失败"),
        GENERATE_START("XHT-USE-0304", LogEvent.Module.ENG, "本地推理开始"),
        GENERATE_DONE("XHT-USE-0305", LogEvent.Module.ENG, "本地推理完成"),
        GENERATE_FAIL("XHT-USE-0306", LogEvent.Module.ENG, "本地推理失败"),
        GENERATE_CANCEL("XHT-USE-0307", LogEvent.Module.ENG, "本地推理取消"),

        SERVER_START("XHT-USE-0401", LogEvent.Module.ENG, "本地 OpenAI 服务已启动"),
        SERVER_STOP("XHT-USE-0402", LogEvent.Module.ENG, "本地 OpenAI 服务已停止"),
        SERVER_REQUEST("XHT-USE-0403", LogEvent.Module.ENG, "本地 OpenAI 服务收到请求"),

        LOG_EXPORT("XHT-USE-0501", LogEvent.Module.SYS, "导出运维日志包"),
        PERSONA_PACK_EXPORT("XHT-USE-0601", LogEvent.Module.BOT, "导出人格包"),
        PERSONA_PACK_IMPORT("XHT-USE-0602", LogEvent.Module.BOT, "导入人格包"),
        ;

        val known: Boolean get() = LogCatalog.isKnown(code)
    }

    /** 记录一次埋点；参数会经过统一脱敏后落盘。 */
    fun track(event: Event, args: Map<String, String> = emptyMap()) {
        AppLog.track(event.module, event.code, event.label, args)
    }
}
