package io.github.sadami3066.sora.data.migration

/** 外部导出包的中间模型（F6-02 / M2）。只保留文本与时间，图片 / 文件 / 工具调用在读取阶段就丢弃。 */
data class ImportedMessage(
    val role: Role,
    val text: String,
    val createdAt: Long,
) {
    enum class Role { User, Assistant }
}

data class ImportedConversation(
    val sourceId: String,
    val title: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<ImportedMessage>,
)

data class ImportedMemory(
    val text: String,
    val createdAt: Long?,
)

data class MigrationBundle(
    val source: Source,
    val conversations: List<ImportedConversation> = emptyList(),
    val memories: List<ImportedMemory> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    enum class Source(val label: String) {
        ChatGpt("chatgpt"),
        Claude("claude"),
    }
}

data class MigrationReport(
    val workspaceName: String?,
    val sessionsWritten: Int,
    val messagesWritten: Int,
    val memoriesWritten: Int,
    val conversationsSkipped: Int,
    val warnings: List<String>,
)