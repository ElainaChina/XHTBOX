package io.github.sadami3066.sora.data.log

/**
 * 错误码目录：code 是稳定主键，中文文案可随时修改，code 改了历史日志就检索不到。
 * 四属性：中文标题 / 可能原因 / 建议动作 / 是否计入健康度
 * （用户主动取消、重试成功类事件不计入健康度，避免污染错误率）。
 *
 * 标记 [RESERVED_PREFIX] 的条目为预留位（对应功能一/三/四接入时启用），
 * 先占住编号保证后续发布后编号不再变化。
 */
object LogCatalog {

    data class Entry(
        val code: String,
        val title: String,
        val cause: String,
        val action: String,
        val affectsHealth: Boolean,
    )

    private val entries: Map<String, Entry> = buildMap {
        // ── SYS 系统 ─────────────────────────────────────────────
        put("XHT-SYS-0101", Entry("XHT-SYS-0101", "应用启动", "—", "—", false))
        put("XHT-SYS-0102", Entry("XHT-SYS-0102", "启动流程完成", "—", "—", false))
        put(
            "XHT-SYS-0001",
            Entry("XHT-SYS-0001", "日志队列溢出，部分低级别日志被丢弃", "日志产生速率短时过高", "无需处理；频繁出现请导出日志反馈", false),
        )
        put(
            "XHT-SYS-0002",
            Entry("XHT-SYS-0002", "日志系统内部异常，已静默降级到 logcat", "磁盘空间不足或写入权限异常", "检查设备剩余存储空间", false),
        )
        put(
            "XHT-SYS-0003",
            Entry("XHT-SYS-0003", "启动阶段组件异常（不影响继续启动）", "见技术原文", "如伴随功能异常，导出日志反馈", false),
        )
        put(
            "XHT-SYS-0301",
            Entry("XHT-SYS-0301", "应用发生未捕获异常（崩溃）", "见技术原文（折叠的堆栈信息）", "在设置页导出日志反馈", true),
        )
        // ── ENG 引擎（功能一预留） ────────────────────────────────
        put("XHT-ENG-0101", Entry("XHT-ENG-0101", "模型文件缺失", "模型文件被移动、删除或下载不完整", "在模型管理页重新下载", true))
        put(
            "XHT-ENG-0103",
            Entry("XHT-ENG-0103", "模型加载失败：内存不足", "可用内存低于模型所需", "关闭其他后台应用，或换用更小的模型", true),
        )
        // ── NET 网络（功能一预留） ────────────────────────────────
        put(
            "XHT-NET-0302",
            Entry("XHT-NET-0302", "下载中断，正在自动重试", "网络波动", "保持网络畅通即可自动恢复", false),
        )
        // ── PLG 插件（功能三/四预留） ─────────────────────────────
        put(
            "XHT-PLG-0401",
            Entry("XHT-PLG-0401", "插件签名校验未通过", "插件包来源异常或被篡改", "从市场重新获取该插件", true),
        )
    }

    /** 查询条目；未收录的 code 返回兜底条目（不丢信息，UI 可渲染）。 */
    fun lookup(code: String): Entry =
        entries[code]
            ?: Entry(code, "未知事件（$code）", "该错误码尚未收录目录", "导出日志反馈以便补充目录", false)

    fun all(): List<Entry> = entries.values.sortedBy { it.code }

    fun isKnown(code: String): Boolean = entries.containsKey(code)
}
