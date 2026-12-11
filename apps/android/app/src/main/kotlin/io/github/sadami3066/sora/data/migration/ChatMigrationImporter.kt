package io.github.sadami3066.sora.data.migration

import io.github.sadami3066.sora.runtime.MemoryEventDraft
import io.github.sadami3066.sora.runtime.MemorySourceKind
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.WorkspaceAdmin
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import io.github.sadami3066.sora.runtime.migration.SessionTranscriptWriter
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 迁移编排（F6-02 / M2）：外部包 → 会话文件 + Memory v3。
 *
 * 三个显式取舍：
 * 1. Bot 由调用方指定或按来源新建一个；ChatGPT 导出没有「项目」字段，本期不做按项目拆 Bot。
 * 2. Memory v3 目前是单库（`agentDir/memory`），没有 Bot 维度，导入的记忆会跨 Bot 共享，用 tag 标记来源。
 * 3. 去重用本地账本（内容哈希），重复导入同一包不会重复写会话与记忆。
 */
class ChatMigrationImporter(
    private val workspaceAdmin: WorkspaceAdmin,
    private val memory: MemoryStore,
    private val writer: SessionTranscriptWriter,
    private val ledgerFile: File,
) {
    private val json = Json

    suspend fun importBundle(
        bundle: MigrationBundle,
        target: RuntimeWorkspace? = null,
        botName: String? = null,
    ): MigrationReport = withContext(Dispatchers.IO) {
        val warnings = bundle.warnings.toMutableList()
        val workspace = target ?: runCatching {
            workspaceAdmin.createWorkspace(
                name = (botName ?: "导入 ${bundle.source.label}").take(48),
                intro = "从 ${bundle.source.label} 迁移",
            )
        }.getOrElse { failure ->
            return@withContext MigrationReport(null, 0, 0, 0, bundle.conversations.size, warnings + "创建 Bot 失败：${failure.message}")
        }
        val ledger = readLedger()
        var sessions = 0
        var messages = 0
        var skipped = 0
        bundle.conversations.forEach { conversation ->
            val trimmed = if (conversation.messages.size > SessionTranscriptWriter.MAX_MESSAGES_PER_SESSION) {
                warnings += "会话「${conversation.title ?: conversation.sourceId}」超出上限，只保留最近的消息"
                conversation.copy(messages = conversation.messages.takeLast(SessionTranscriptWriter.MAX_MESSAGES_PER_SESSION))
            } else {
                conversation
            }
            val hash = hash("${bundle.source.label}:${trimmed.sourceId}:${trimmed.messages.size}:${trimmed.updatedAt}")
            if (!ledger.add(hash)) {
                skipped += 1
                return@forEach
            }
            val entries = trimmed.messages.map { message ->
                SessionTranscriptWriter.Entry(
                    role = if (message.role == ImportedMessage.Role.User) {
                        SessionTranscriptWriter.Role.User
                    } else {
                        SessionTranscriptWriter.Role.Assistant
                    },
                    text = message.text,
                    timestamp = message.createdAt,
                )
            }
            val result = writer.write(
                cwd = workspace.cwd,
                sourceId = trimmed.sourceId,
                title = trimmed.title,
                createdAt = trimmed.createdAt,
                entries = entries,
            )
            if (result.ok) {
                sessions += 1
                messages += trimmed.messages.size
            } else {
                skipped += 1
                result.error?.let { warnings += it }
            }
        }
        var memories = 0
        bundle.memories.forEach { memoryEntry ->
            val text = memoryEntry.text.trim()
            if (text.isEmpty()) return@forEach
            val hash = hash("${bundle.source.label}:memory:$text")
            if (!ledger.add(hash)) return@forEach
            val saved = runCatching {
                memory.saveEvent(
                    MemoryEventDraft(
                        content = text,
                        tags = listOf("migration", bundle.source.label),
                        sourceKind = MemorySourceKind.MIGRATION_V2,
                        eventTime = memoryEntry.createdAt,
                        importance = 2,
                    ),
                    userSummary = "从 ${bundle.source.label} 导入一条记忆",
                )
            }
            if (saved.isSuccess) {
                memories += 1
            } else {
                ledger.remove(hash)
                warnings += "记忆写入失败：${saved.exceptionOrNull()?.message}"
            }
        }
        writeLedger(ledger)
        MigrationReport(workspace.name, sessions, messages, memories, skipped, warnings)
    }

    private fun readLedger(): MutableSet<String> {
        if (!ledgerFile.isFile) return mutableSetOf()
        return runCatching {
            (json.parseToJsonElement(ledgerFile.readText(Charsets.UTF_8)) as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.toMutableSet()
        }.getOrNull() ?: mutableSetOf()
    }

    private fun writeLedger(ledger: Set<String>) {
        runCatching {
            ledgerFile.parentFile?.mkdirs()
            val array = JsonArray(ledger.sorted().map { JsonPrimitive(it) })
            ledgerFile.writeText(json.encodeToString(JsonArray.serializer(), array), Charsets.UTF_8)
        }
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}