package io.github.sadami3066.sora.data.migration

import java.time.OffsetDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * ChatGPT / Claude 官方导出包读取（F6-02 / M2）。
 *
 * 只做「能读多少读多少」：未知节点、分支、附件、工具调用一律跳过并累计提示，
 * 不做语义猜测，也不调用任何网络接口。字段名按两家 2025 版导出格式，缺失时降级为空。
 */
object ChatGptExportReader {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun readConversations(text: String): List<ImportedConversation> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val array = root as? JsonArray ?: return emptyList()
        return array.mapNotNull { element -> (element as? JsonObject)?.let(::readConversation) }
    }

    private fun readConversation(obj: JsonObject): ImportedConversation? {
        val id = obj.string("id") ?: obj.string("conversation_id") ?: return null
        val messages = mutableListOf<ImportedMessage>()
        val mapping = obj["mapping"] as? JsonObject
        mapping?.values?.forEach { node ->
            val message = (node as? JsonObject)?.get("message") as? JsonObject ?: return@forEach
            val role = ((message["author"] as? JsonObject)?.string("role")).orEmpty()
            val importedRole = when (role) {
                "user" -> ImportedMessage.Role.User
                "assistant" -> ImportedMessage.Role.Assistant
                else -> return@forEach
            }
            val textValue = readContent(message["content"] as? JsonObject) ?: return@forEach
            if (textValue.isBlank()) return@forEach
            messages += ImportedMessage(importedRole, textValue, epochMillis(message["create_time"]))
        }
        if (messages.isEmpty()) return null
        val ordered = messages.sortedBy { it.createdAt }
        return ImportedConversation(
            sourceId = id,
            title = obj.string("title")?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = epochMillis(obj["create_time"]).takeIf { it > 0 } ?: ordered.first().createdAt,
            updatedAt = epochMillis(obj["update_time"]).takeIf { it > 0 } ?: ordered.last().createdAt,
            messages = ordered,
        )
    }

    private fun readContent(content: JsonObject?): String? {
        if (content == null) return null
        val type = content.string("content_type")
        if (type != null && type != "text") return null
        val parts = content["parts"] as? JsonArray ?: return null
        val text = parts.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .filter { it.isNotBlank() }
            .joinToString("\n")
        return text.ifBlank { null }
    }

    private fun epochMillis(element: kotlinx.serialization.json.JsonElement?): Long {
        val primitive = element as? JsonPrimitive ?: return 0L
        val seconds = primitive.doubleOrNull ?: primitive.contentOrNull?.toDoubleOrNull() ?: return 0L
        return (seconds * 1000.0).toLong()
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

object ClaudeExportReader {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun readConversations(text: String): List<ImportedConversation> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val array = root as? JsonArray ?: ((root as? JsonObject)?.get("conversations") as? JsonArray) ?: return emptyList()
        return array.mapNotNull { element -> (element as? JsonObject)?.let(::readConversation) }
    }

    fun readMemories(text: String): List<ImportedMemory> {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val array = root as? JsonArray ?: ((root as? JsonObject)?.get("memories") as? JsonArray) ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val textValue = obj.string("memory") ?: obj.string("content") ?: obj.string("text") ?: return@mapNotNull null
            if (textValue.isBlank()) null else ImportedMemory(textValue.trim(), isoMillis(obj["created_at"]))
        }
    }

    private fun readConversation(obj: JsonObject): ImportedConversation? {
        val id = obj.string("uuid") ?: obj.string("id") ?: return null
        val array = obj["chat_messages"] as? JsonArray ?: return null
        val messages = array.mapNotNull { element ->
            val message = element as? JsonObject ?: return@mapNotNull null
            val sender = message.string("sender").orEmpty()
            val role = when (sender) {
                "human" -> ImportedMessage.Role.User
                "assistant" -> ImportedMessage.Role.Assistant
                else -> return@mapNotNull null
            }
            val textValue = message.string("text")?.trim().orEmpty()
            if (textValue.isBlank()) return@mapNotNull null
            ImportedMessage(role, textValue, isoMillis(message["created_at"]))
        }
        if (messages.isEmpty()) return null
        val ordered = messages.sortedBy { it.createdAt }
        return ImportedConversation(
            sourceId = id,
            title = obj.string("name")?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = isoMillis(obj["created_at"]).takeIf { it > 0 } ?: ordered.first().createdAt,
            updatedAt = isoMillis(obj["updated_at"]).takeIf { it > 0 } ?: ordered.last().createdAt,
            messages = ordered,
        )
    }

    private fun isoMillis(element: kotlinx.serialization.json.JsonElement?): Long {
        val raw = (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return 0L
        return runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrDefault(0L)
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}