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
            "XHT-SYS-0004",
            Entry("XHT-SYS-0004", "主日志目录不可写，已切换到兜底目录", "应用私有目录被清理或存储权限异常", "重启应用；若持续出现请导出日志反馈", false),
        )
        put(
            "XHT-SYS-0003",
            Entry("XHT-SYS-0003", "启动阶段组件异常（不影响继续启动）", "见技术原文", "如伴随功能异常，导出日志反馈", false),
        )
        put(
            "XHT-SYS-0301",
            Entry("XHT-SYS-0301", "应用发生未捕获异常（崩溃）", "见技术原文（折叠的堆栈信息）", "在设置页导出日志反馈", true),
        )
        put(
            "XHT-SYS-0302",
            Entry(
                "XHT-SYS-0302",
                "上次应用异常退出（ApplicationExitInfo）",
                "上次运行发生 native 崩溃、普通崩溃、低内存被系统终止或应用无响应（ANR）",
                "无需处理；若伴随功能异常，导出日志反馈",
                true,
            ),
        )
        put(
            "XHT-SYS-0303",
            Entry(
                "XHT-SYS-0303",
                "速度档位重载失败",
                "切换省电/均衡/极速后重新加载本地模型失败",
                "重新选择模型或重启应用；仍失败请导出日志反馈",
                true,
            ),
        )
        put(
            "XHT-SYS-0404",
            Entry(
                "XHT-SYS-0404",
                "对话负载超出预算，已裁剪历史消息",
                "会话历史过长，超出本地模型上下文预算",
                "无需处理；已保留 system 提示与最新消息，继续对话即可",
                false,
            ),
        )
        put(
            "XHT-SYS-0405",
            Entry(
                "XHT-SYS-0405",
                "内存预检：上下文降档",
                "可用内存不足以按原上下文长度加载本地模型",
                "无需处理；已自动降档，仍失败请关闭后台应用或换用更小的模型",
                false,
            ),
        )
        put(
            "XHT-SYS-0505",
            Entry("XHT-SYS-0505", "本地服务收到无法解析的对话请求", "请求体格式与本地服务兼容范围不符", "已在日志记录请求头部，导出日志反馈", true),
        )
        put(
            "XHT-SYS-0506",
            Entry(
                "XHT-SYS-0506",
                "对话负载超出本地上下文预算，已拒绝",
                "单条消息（含 system 提示）自身超出预算，无法通过裁剪历史修复",
                "缩短本次输入或开新会话后重试",
                true,
            ),
        )
        put(
            "XHT-SYS-0507",
            Entry(
                "XHT-SYS-0507",
                "内存预检未通过",
                "可用内存低于加载模型的最低估算需求（模型文件 ×1.4 + 上下文 KV 开销，2048 上下文仍不足）",
                "关闭其他后台应用后重试，或换用更小的模型",
                true,
            ),
        )
        // ── ENG 引擎（功能一预留） ────────────────────────────────
        put("XHT-ENG-0101", Entry("XHT-ENG-0101", "模型文件缺失", "模型文件被移动、删除或下载不完整", "在模型管理页重新下载", true))
        put(
            "XHT-ENG-0103",
            Entry("XHT-ENG-0103", "模型加载失败：内存不足", "可用内存低于模型所需", "关闭其他后台应用，或换用更小的模型", true),
        )
        put("XHT-ENG-0105", Entry("XHT-ENG-0105", "模型下载完成", "—", "—", false))
        put("XHT-ENG-0106", Entry("XHT-ENG-0106", "本地 OpenAI 服务启动失败", "端口被占用或权限异常", "更换端口后重试", true))
        put("XHT-ENG-0110", Entry("XHT-ENG-0110", "速度档位已改，生成中暂不重载", "当前有生成任务在跑", "停止生成后再切换速度", false))
        put("XHT-ENG-0111", Entry("XHT-ENG-0111", "速度档位已生效", "—", "—", false))
        // ── NET 网络（功能一） ────────────────────────────────────
        put("XHT-NET-0301", Entry("XHT-NET-0301", "模型文件校验失败", "下载内容损坏或源文件已变更", "删除后重新下载", true))
        put(
            "XHT-NET-0302",
            Entry("XHT-NET-0302", "下载中断，正在自动重试", "网络波动或当前源不可用", "保持网络畅通即可自动恢复", false),
        )
        // ── PLG 插件（功能三/四预留） ─────────────────────────────
        put(
            "XHT-PLG-0401",
            Entry("XHT-PLG-0401", "插件签名校验未通过", "插件包来源异常或被篡改", "从市场重新获取该插件", true),
        )
        // ── BOT 人格包（F5-02a，M1 导出） ─────────────────────────
        put(
            "XHT-BOT-0101",
            Entry(
                "XHT-BOT-0101",
                "人格包导出失败",
                "记忆读取异常、存储空间不足，或导出内容未通过结构自检",
                "查看详情后重试；仍失败请导出日志反馈",
                true,
            ),
        )
        put(
            "XHT-BOT-0102",
            Entry("XHT-BOT-0102", "人格包分享失败", "系统分享组件不可用或导出文件被清理", "重新导出并分享", true),
        )
        // ── USE 使用埋点（M3，仅本地留存，零上报） ─────────────────
        put("XHT-USE-0101", Entry("XHT-USE-0101", "发送聊天消息", "—", "—", false))
        put("XHT-USE-0201", Entry("XHT-USE-0201", "打开模型管理", "—", "—", false))
        put("XHT-USE-0202", Entry("XHT-USE-0202", "开始下载模型", "—", "—", false))
        put("XHT-USE-0203", Entry("XHT-USE-0203", "模型下载完成", "—", "—", false))
        put("XHT-USE-0204", Entry("XHT-USE-0204", "模型下载失败", "网络中断、存储不足或校验不通过", "检查网络与存储后重试", true))
        put("XHT-USE-0205", Entry("XHT-USE-0205", "取消模型下载", "—", "—", false))
        put("XHT-USE-0206", Entry("XHT-USE-0206", "删除本地模型", "—", "—", false))
        put("XHT-USE-0301", Entry("XHT-USE-0301", "开始加载本地模型", "—", "—", false))
        put("XHT-USE-0302", Entry("XHT-USE-0302", "本地模型加载完成", "—", "—", false))
        put(
            "XHT-USE-0303",
            Entry(
                "XHT-USE-0303",
                "本地模型加载失败/服务启动超时",
                "模型损坏、内存不足、运行库缺失，或发送时拉起本地服务 15 秒内未就绪",
                "查看详情后重试；仍失败请更换模型或导出日志反馈",
                true,
            ),
        )
        put("XHT-USE-0304", Entry("XHT-USE-0304", "本地推理开始", "—", "—", false))
        put("XHT-USE-0305", Entry("XHT-USE-0305", "本地推理完成", "—", "—", false))
        put("XHT-USE-0306", Entry("XHT-USE-0306", "本地推理失败", "引擎异常或内存不足", "重试；频繁失败请导出日志", true))
        put("XHT-USE-0307", Entry("XHT-USE-0307", "本地推理取消", "—", "—", false))
        put("XHT-USE-0401", Entry("XHT-USE-0401", "本地 OpenAI 服务已启动", "—", "—", false))
        put("XHT-USE-0402", Entry("XHT-USE-0402", "本地 OpenAI 服务已停止", "—", "—", false))
        put("XHT-USE-0403", Entry("XHT-USE-0403", "本地 OpenAI 服务收到请求", "—", "—", false))
        put("XHT-USE-0501", Entry("XHT-USE-0501", "导出运维日志包", "—", "—", false))
        put("XHT-USE-0601", Entry("XHT-USE-0601", "导出人格包", "—", "—", false))
    }

    /** 查询条目；未收录的 code 返回兜底条目（不丢信息，UI 可渲染）。 */
    fun lookup(code: String): Entry =
        entries[code]
            ?: Entry(code, "未知事件（$code）", "该错误码尚未收录目录", "导出日志反馈以便补充目录", false)

    fun all(): List<Entry> = entries.values.sortedBy { it.code }

    fun isKnown(code: String): Boolean = entries.containsKey(code)
}
