package io.github.sadami3066.sora.runtime.character

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** 解析结果：成功时附带「降级提示」，失败时只给第一处错误。 */
sealed interface CharacterCardParseResult {
    data class Success(val card: CharacterCardV3, val warnings: List<String>) : CharacterCardParseResult

    data class Failure(val message: String) : CharacterCardParseResult
}

/**
 * CCv3 编解码（F6-01 / M1）：手写校验，不引入 valibot 或 JSON Schema 依赖。
 *
 * 兼容口径：`spec=chara_card_v2/v3` 且带 `data` 节点按新版解析；无 `data` 的平铺对象按 v1 兼容读取并给出提示。
 */
object CharacterCardCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): CharacterCardParseResult {
        val root = runCatching { json.parseToJsonElement(text.trim()).jsonObject }
            .getOrElse { return CharacterCardParseResult.Failure("卡片不是合法的 JSON 对象") }
        val warnings = mutableListOf<String>()
        val dataNode = root["data"] as? JsonObject
        val spec = root.string("spec").orEmpty()
        val dataObject = when {
            dataNode != null -> dataNode
            root.containsKey(CharacterCardV3.FIELD_NAME) -> {
                warnings += "卡片没有 data 节点，按 v1 平铺格式读取"
                root
            }

            else -> return CharacterCardParseResult.Failure("卡片缺少 data 节点")
        }
        if (dataNode != null && spec.isNotBlank() && spec != CharacterCardV3.SPEC_V2 && spec != CharacterCardV3.SPEC_V3) {
            warnings += "未知卡规范 $spec，按 CCv3 字段读取"
        }
        val name = dataObject.string(CharacterCardV3.FIELD_NAME).orEmpty().trim()
        if (name.isBlank()) return CharacterCardParseResult.Failure("卡片缺少角色名（name）")
        val data = CharacterCardData(
            name = name,
            description = dataObject.string(CharacterCardV3.FIELD_DESCRIPTION).orEmpty(),
            personality = dataObject.string(CharacterCardV3.FIELD_PERSONALITY).orEmpty(),
            scenario = dataObject.string(CharacterCardV3.FIELD_SCENARIO).orEmpty(),
            firstMes = dataObject.string(CharacterCardV3.FIELD_FIRST_MES).orEmpty(),
            mesExample = dataObject.string(CharacterCardV3.FIELD_MES_EXAMPLE).orEmpty(),
            creatorNotes = dataObject.string(CharacterCardV3.FIELD_CREATOR_NOTES).orEmpty(),
            systemPrompt = dataObject.string(CharacterCardV3.FIELD_SYSTEM_PROMPT).orEmpty(),
            postHistoryInstructions = dataObject.string(CharacterCardV3.FIELD_POST_HISTORY).orEmpty(),
            alternateGreetings = dataObject.stringList(CharacterCardV3.FIELD_ALTERNATE_GREETINGS),
            tags = dataObject.stringList(CharacterCardV3.FIELD_TAGS),
            creator = dataObject.string(CharacterCardV3.FIELD_CREATOR).orEmpty(),
            characterVersion = dataObject.string(CharacterCardV3.FIELD_CHARACTER_VERSION).orEmpty(),
            nickname = dataObject.string(CharacterCardV3.FIELD_NICKNAME).orEmpty(),
            characterBook = dataObject[CharacterCardV3.FIELD_CHARACTER_BOOK] as? JsonObject,
            assets = (dataObject[CharacterCardV3.FIELD_ASSETS] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                .orEmpty(),
        )
        if (!data.hasPersonaText) warnings += "卡片没有 description / personality / scenario / system_prompt 正文"
        if (data.characterBook != null) warnings += "character_book（世界书）已暂存，M1 不启用"
        if (data.assets.isNotEmpty()) warnings += "卡内附带的立绘资源未使用，只用当前头像"
        val specResolved = when {
            spec == CharacterCardV3.SPEC_V3 -> CharacterCardV3.SPEC_V3
            spec == CharacterCardV3.SPEC_V2 -> CharacterCardV3.SPEC_V2
            dataNode == null -> "chara_card_v1"
            else -> CharacterCardV3.SPEC_V3
        }
        val card = CharacterCardV3(
            spec = specResolved,
            specVersion = root.string("spec_version").orEmpty()
                .ifBlank { if (specResolved == CharacterCardV3.SPEC_V3) CharacterCardV3.SPEC_VERSION else "2.0" },
            data = data,
            raw = root,
        )
        return CharacterCardParseResult.Success(card, warnings)
    }

    /** 序列化为 JSON 文本：以原始对象为基底覆盖已知字段，未知字段原样保留。 */
    fun encode(card: CharacterCardV3): String {
        val originalData = card.raw["data"] as? JsonObject
        val dataObject = buildJsonObject {
            originalData?.forEach { (key, value) -> put(key, value) }
            val data = card.data
            put(CharacterCardV3.FIELD_NAME, data.name)
            put(CharacterCardV3.FIELD_DESCRIPTION, data.description)
            put(CharacterCardV3.FIELD_PERSONALITY, data.personality)
            put(CharacterCardV3.FIELD_SCENARIO, data.scenario)
            put(CharacterCardV3.FIELD_FIRST_MES, data.firstMes)
            put(CharacterCardV3.FIELD_MES_EXAMPLE, data.mesExample)
            put(CharacterCardV3.FIELD_SYSTEM_PROMPT, data.systemPrompt)
            put(CharacterCardV3.FIELD_POST_HISTORY, data.postHistoryInstructions)
            if (data.creatorNotes.isNotBlank()) put(CharacterCardV3.FIELD_CREATOR_NOTES, data.creatorNotes)
            if (data.creator.isNotBlank()) put(CharacterCardV3.FIELD_CREATOR, data.creator)
            if (data.characterVersion.isNotBlank()) put(CharacterCardV3.FIELD_CHARACTER_VERSION, data.characterVersion)
            if (data.nickname.isNotBlank()) put(CharacterCardV3.FIELD_NICKNAME, data.nickname)
            put(CharacterCardV3.FIELD_ALTERNATE_GREETINGS, strings(data.alternateGreetings))
            put(CharacterCardV3.FIELD_TAGS, strings(data.tags))
            data.characterBook?.let { put(CharacterCardV3.FIELD_CHARACTER_BOOK, it) }
            if (data.assets.isNotEmpty()) put(CharacterCardV3.FIELD_ASSETS, JsonArray(data.assets))
        }
        val root = buildJsonObject {
            card.raw.forEach { (key, value) -> put(key, value) }
            put("spec", card.spec)
            put("spec_version", card.specVersion)
            put("data", dataObject)
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** 导出前自检：只返回第一处错误，null 表示可导出。 */
    fun firstError(card: CharacterCardV3): String? = when {
        card.data.name.isBlank() -> "角色名为空"
        card.data.name.length > MAX_NAME_LENGTH -> "角色名超过 $MAX_NAME_LENGTH 字"
        !card.data.hasPersonaText -> "卡片没有可导出的人设正文"
        else -> null
    }

    private fun strings(values: List<String>): JsonArray =
        buildJsonArray { values.filter { it.isNotBlank() }.forEach { add(JsonPrimitive(it)) } }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.stringList(key: String): List<String> {
        val array = this[key] as? JsonArray ?: return emptyList()
        return array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { text -> text.isNotBlank() } }
    }

    private const val MAX_NAME_LENGTH = 64

}