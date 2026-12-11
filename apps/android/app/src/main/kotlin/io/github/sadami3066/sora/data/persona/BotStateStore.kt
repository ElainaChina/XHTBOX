package io.github.sadami3066.sora.data.persona

import io.github.sadami3066.sora.runtime.AtomicFileIo
import io.github.sadami3066.sora.runtime.persona.PersonaStatePrompt
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** 每 Bot 轻量 KV：心情 + 长期偏好（M3）。不进 Memory 表，也不承载人格本体。 */
data class BotPersonaState(
    val mood: String? = null,
    val preferences: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = mood.isNullOrBlank() && preferences.isEmpty()
}

/**
 * M3 成长与心情（计划书 1.11.2 M3 第 2 条）：
 * 每 Bot 一个 JSON 小文件（`<root>/<botId>.json`），字段只有 mood / preferences。
 * 读取路径每轮提示构建都会走一次，文件很小且原子写；损坏时按空状态处理，不阻塞对话。
 */
class BotStateStore(private val rootDir: File) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun read(botId: String): BotPersonaState = withContext(Dispatchers.IO) {
        val file = fileFor(botId)
        if (!file.isFile) return@withContext BotPersonaState()
        val root = runCatching {
            json.parseToJsonElement(file.readText(Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: return@withContext BotPersonaState()
        BotPersonaState(
            mood = root.text("mood")?.trim()?.takeIf { it.isNotEmpty() },
            preferences = root.stringList("preferences")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct(),
        )
    }

    suspend fun write(botId: String, state: BotPersonaState): Unit = withContext(Dispatchers.IO) {
        val file = fileFor(botId)
        val mood = state.mood?.trim()?.take(PersonaStatePrompt.MAX_MOOD_CHARS)?.takeIf { it.isNotEmpty() }
        val preferences = state.preferences
            .map { it.trim().take(PersonaStatePrompt.MAX_PREFERENCE_CHARS) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(PersonaStatePrompt.MAX_PREFERENCES)
        if (mood == null && preferences.isEmpty()) {
            if (file.exists()) file.delete()
            return@withContext
        }
        rootDir.mkdirs()
        val payload = buildJsonObject {
            mood?.let { put("mood", it) }
            put("preferences", buildJsonArray { preferences.forEach { add(JsonPrimitive(it)) } })
        }
        AtomicFileIo.writeBytesAtomicallySync(file, payload.toString().toByteArray(Charsets.UTF_8))
    }

    private fun fileFor(botId: String): File {
        val safe = botId.trim()
            .map { char -> if (char.isLetterOrDigit() || char == '-' || char == '_') char else '-' }
            .joinToString("")
            .ifEmpty { "bot" }
        return File(rootDir, "$safe.json")
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.stringList(key: String): List<String> {
        val array = this[key] as? JsonArray ?: return emptyList()
        return array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }

    companion object {
        /** 与 RuntimeGraph 注入侧共用的固定目录（相对 filesDir）。 */
        const val DIR = "state/bot-state"
    }
}
