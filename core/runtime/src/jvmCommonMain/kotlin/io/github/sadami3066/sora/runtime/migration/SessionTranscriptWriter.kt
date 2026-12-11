package io.github.sadami3066.sora.runtime.migration

import io.github.sadami3066.sora.sdk.coding.paths.AgentPaths
import io.github.sadami3066.sora.sdk.coding.session.SessionManager
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * 把外部会话写成可继续的本地会话文件（F6-02 / M2）。
 *
 * 写入格式与 SDK 落盘一致：首行 `{"type":"session",...}`，其后每行 `{"type":"message",...}`，
 * 可选 `session_info` 承载标题。**写完必须回读校验**：用 `SessionManager.open(...)` 打开一次，
 * 拿不到分支就删文件并报错，避免把 SDK 读不懂的残档留在会话目录里。
 *
 * 放在 runtime 而不是 app：写入依赖 okio 与 SDK 会话实现，app 模块没有 okio 的编译期依赖。
 */
class SessionTranscriptWriter(private val agentDir: File) {

    data class Entry(val role: Role, val text: String, val timestamp: Long)

    enum class Role { User, Assistant }

    data class Result(val file: File?, val error: String? = null) {
        val ok: Boolean get() = file != null
    }

    suspend fun write(
        cwd: String,
        sourceId: String,
        title: String?,
        createdAt: Long,
        entries: List<Entry>,
    ): Result = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext Result(null, "没有可写入的消息")
        val sessionsDir = AgentPaths(cwd.toPath(), agentDir.absolutePath.toPath()).sessionsForCwd().toFile()
        sessionsDir.mkdirs()
        val sessionId = "mig-${sourceId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(32).ifBlank { UUID.randomUUID().toString() }}"
        val file = File(sessionsDir, "$sessionId.jsonl")
        if (file.exists()) return@withContext Result(null, "会话已存在，跳过")
        val lines = buildList {
            add(header(sessionId, cwd, createdAt))
            entries.forEachIndexed { index, entry ->
                add(messageLine("$sessionId-m$index", entry))
            }
            title?.takeIf { it.isNotBlank() }?.let { add(infoLine("$sessionId-n", it, createdAt)) }
        }
        val written = runCatching { file.writeText(lines.joinToString("\n") + "\n", Charsets.UTF_8) }.isSuccess
        if (!written) return@withContext Result(null, "写入会话文件失败")
        val verified = runCatching {
            SessionManager.open(file.absolutePath.toPath(), FileSystem.SYSTEM, cwd.toPath()).getBranch()
        }.getOrNull()
        if (verified.isNullOrEmpty()) {
            file.delete()
            return@withContext Result(null, "会话文件未通过 SDK 校验，已删除")
        }
        Result(file)
    }

    fun messageLine(id: String, entry: Entry): String = buildJsonObject {
        put("type", "message")
        put("id", id)
        put("parentId", null as String?)
        put("timestamp", iso(entry.timestamp))
        put(
            "message",
            buildJsonObject {
                put("role", if (entry.role == Role.User) "user" else "assistant")
                put(
                    "content",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("type", "text")
                                put("text", entry.text)
                            },
                        )
                    },
                )
            },
        )
    }.encode()

    private fun header(sessionId: String, cwd: String, createdAt: Long): String = buildJsonObject {
        put("type", "session")
        put("version", 3)
        put("id", sessionId)
        put("timestamp", iso(createdAt))
        put("cwd", cwd)
        put("parentSession", null as String?)
    }.encode()

    private fun infoLine(id: String, title: String, createdAt: Long): String = buildJsonObject {
        put("type", "session_info")
        put("id", id)
        put("parentId", null as String?)
        put("timestamp", iso(createdAt))
        put("name", title)
    }.encode()

    private fun JsonObject.encode(): String = Json.encodeToString(JsonObject.serializer(), this)

    private fun iso(millis: Long): String = Instant.ofEpochMilli(millis.coerceAtLeast(0L)).toString()

    companion object {
        /** 单会话消息上限：超出的老消息丢弃并在报告里提示，避免一次导入把内存打满。 */
        const val MAX_MESSAGES_PER_SESSION = 1500
    }
}