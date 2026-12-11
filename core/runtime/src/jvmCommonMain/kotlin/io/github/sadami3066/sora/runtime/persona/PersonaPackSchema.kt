package io.github.sadami3066.sora.runtime.persona

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * persona/v1 人格包格式（边界交换格式，兼容计划书 1.11.1 投影表）。
 * 运行时单一真源（Bot 设定 + Memory v3）不在此处；本文件只定义包内数据形状与 JSON 编解码。
 */
object PersonaPackFormat {
    const val SCHEMA = "persona/v1"

    // zip 内固定目录结构（解包与校验都以此为白名单基准）
    const val ENTRY_PERSONA = "persona.json"
    const val ENTRY_CONFIG = "persona.config.json"
    const val ENTRY_FRAGMENTS = "memories/fragments.json"
    const val ENTRY_RELATIONSHIP = "relationship.json"
    const val ENTRY_STATE = "state.json"
    const val ENTRY_SKILLS = "skills/enabled.json"
    const val ENTRY_ASSETS_DIR = "assets/"

    /** M3 每日 diary 归档目录：`diary/YYYY-MM-DD.md`，只读归档，不进上下文。 */
    const val ENTRY_DIARY_DIR = "diary/"
    val DIARY_FILE_REGEX = Regex("""\d{4}-\d{2}-\d{2}\.md""")

    /** 包内允许的记忆域：人格包只承载用户个人域数据，其余域（工作/学习等）一律不出包。 */
    const val ALLOWED_DOMAIN = "PERSONAL"

    /** living profile 承载成长特质的专用 slug：计划书写作 growth/traits，但 MemoryLimits.normalizeSlug
     *  不允许 '/'（归一为 '_'），运行时实际 slug 为 growth_traits；M2 导入 / M3 运行时两侧一致。 */
    const val GROWTH_TRAITS_SLUG = "growth_traits"

    // 解包安全限额（编解码与校验器共用）
    internal const val MAX_ENTRY_BYTES = 32L * 1024 * 1024
    internal const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    internal const val MAX_ENTRIES = 512

    val KNOWN_ENTRIES: Set<String> = setOf(
        ENTRY_PERSONA,
        ENTRY_CONFIG,
        ENTRY_FRAGMENTS,
        ENTRY_RELATIONSHIP,
        ENTRY_STATE,
        ENTRY_SKILLS,
    )
}

/** persona.json：身份 / 性格 / 边界。 */
data class PersonaIdentityPack(
    val name: String,
    val personality: String? = null,
    val boundaries: List<String> = emptyList(),
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        put(
            "identity",
            buildJsonObject { put("name", name) },
        )
        personality?.let { put("personality", it) }
        if (boundaries.isNotEmpty()) {
            put("boundaries", buildJsonArray { boundaries.forEach { add(JsonPrimitive(it)) } })
        }
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaIdentityPack? {
            val schema = root.text("schema") ?: return null
            if (schema != PersonaPackFormat.SCHEMA) return null
            val identity = root["identity"] as? JsonObject
            val name = identity?.text("name")?.trim().orEmpty()
            return PersonaIdentityPack(
                name = name,
                personality = root.text("personality")?.trim()?.takeIf { it.isNotEmpty() },
                boundaries = root.stringList("boundaries"),
            )
        }
    }
}

/** persona.config.json slots：defaultModel 建议值 + 能力开关建议。 */
data class PersonaModelSlot(
    val providerId: String,
    val modelId: String,
    val thinkingLevel: String,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("providerId", providerId)
        put("modelId", modelId)
        put("thinkingLevel", thinkingLevel)
    }

    companion object {
        fun fromJson(obj: JsonObject): PersonaModelSlot? {
            val providerId = obj.text("providerId")?.trim().orEmpty()
            val modelId = obj.text("modelId")?.trim().orEmpty()
            if (providerId.isEmpty() || modelId.isEmpty()) return null
            return PersonaModelSlot(
                providerId = providerId,
                modelId = modelId,
                thinkingLevel = obj.text("thinkingLevel")?.trim()?.ifEmpty { null } ?: "OFF",
            )
        }
    }
}

/** 能力开关建议（技能启用清单不在此处，走 skills/enabled.json）。 */
data class PersonaCapabilitySlots(
    val plugins: List<String> = emptyList(),
    val mcpServers: List<String> = emptyList(),
    val screenTools: Boolean = false,
    val browserTools: Boolean = false,
    val memoryDispatch: Boolean = false,
    val memoryScope: String = "PERSONAL",
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("plugins", buildJsonArray { plugins.forEach { add(JsonPrimitive(it)) } })
        put("mcpServers", buildJsonArray { mcpServers.forEach { add(JsonPrimitive(it)) } })
        put("screenTools", screenTools)
        put("browserTools", browserTools)
        put("memoryDispatch", memoryDispatch)
        put("memoryScope", memoryScope)
    }

    companion object {
        fun fromJson(obj: JsonObject): PersonaCapabilitySlots = PersonaCapabilitySlots(
            plugins = obj.stringList("plugins"),
            mcpServers = obj.stringList("mcpServers"),
            screenTools = obj.boolean("screenTools") ?: false,
            browserTools = obj.boolean("browserTools") ?: false,
            memoryDispatch = obj.boolean("memoryDispatch") ?: false,
            memoryScope = obj.text("memoryScope")?.trim()?.ifEmpty { null } ?: "PERSONAL",
        )
    }
}

data class PersonaConfigPack(
    val defaultModel: PersonaModelSlot? = null,
    val capabilities: PersonaCapabilitySlots? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        put(
            "slots",
            buildJsonObject {
                defaultModel?.let { put("defaultModel", it.toJson()) }
                capabilities?.let { put("capabilities", it.toJson()) }
            },
        )
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaConfigPack? {
            if (root.text("schema") != PersonaPackFormat.SCHEMA) return null
            val slots = root["slots"] as? JsonObject ?: return PersonaConfigPack()
            return PersonaConfigPack(
                defaultModel = (slots["defaultModel"] as? JsonObject)
                    ?.let { PersonaModelSlot.fromJson(it) },
                capabilities = (slots["capabilities"] as? JsonObject)
                    ?.let { PersonaCapabilitySlots.fromJson(it) },
            )
        }
    }
}

/** memories/fragments.json：双时间线事件（eventTime 事件时间 + recordedAt 记录时间）。 */
data class PersonaFragment(
    val id: String,
    val kind: String,
    val content: String,
    val eventTime: Long,
    val recordedAt: Long,
    val domain: String = PersonaPackFormat.ALLOWED_DOMAIN,
    val tags: List<String> = emptyList(),
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("kind", kind)
        put("content", content)
        put("eventTime", eventTime)
        put("recordedAt", recordedAt)
        put("domain", domain)
        if (tags.isNotEmpty()) {
            put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
        }
    }

    companion object {
        fun fromJson(obj: JsonObject): PersonaFragment? {
            val id = obj.text("id")?.trim().orEmpty()
            val content = obj.text("content") ?: return null
            return PersonaFragment(
                id = id,
                kind = obj.text("kind")?.trim().orEmpty(),
                content = content,
                eventTime = obj.long("eventTime") ?: 0L,
                recordedAt = obj.long("recordedAt") ?: 0L,
                domain = obj.text("domain")?.trim()?.ifEmpty { null } ?: PersonaPackFormat.ALLOWED_DOMAIN,
                tags = obj.stringList("tags"),
            )
        }
    }
}

data class PersonaFragmentsPack(val fragments: List<PersonaFragment> = emptyList()) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        put("fragments", buildJsonArray { fragments.forEach { add(it.toJson()) } })
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaFragmentsPack? {
            if (root.text("schema") != PersonaPackFormat.SCHEMA) return null
            val array = root["fragments"] as? JsonArray ?: return PersonaFragmentsPack()
            return PersonaFragmentsPack(
                array.mapNotNull { (it as? JsonObject)?.let(PersonaFragment::fromJson) },
            )
        }
    }
}

/** relationship.json：关系图投影 + 关系类事件台账。 */
data class PersonaRelation(
    val from: String,
    val to: String,
    val type: String,
    val label: String? = null,
)

data class PersonaLedgerEntry(
    val id: String,
    val kind: String,
    val content: String,
    val eventTime: Long,
    val recordedAt: Long,
)

data class PersonaRelationshipPack(
    val relations: List<PersonaRelation> = emptyList(),
    val ledger: List<PersonaLedgerEntry> = emptyList(),
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        put(
            "relations",
            buildJsonArray {
                relations.forEach { relation ->
                    add(
                        buildJsonObject {
                            put("from", relation.from)
                            put("to", relation.to)
                            put("type", relation.type)
                            relation.label?.let { put("label", it) }
                        },
                    )
                }
            },
        )
        put(
            "ledger",
            buildJsonArray {
                ledger.forEach { entry ->
                    add(
                        buildJsonObject {
                            put("id", entry.id)
                            put("kind", entry.kind)
                            put("content", entry.content)
                            put("eventTime", entry.eventTime)
                            put("recordedAt", entry.recordedAt)
                        },
                    )
                }
            },
        )
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaRelationshipPack? {
            if (root.text("schema") != PersonaPackFormat.SCHEMA) return null
            val relations = (root["relations"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::relationFromJson) }
            val ledger = (root["ledger"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::ledgerFromJson) }
            return PersonaRelationshipPack(relations = relations, ledger = ledger)
        }

        private fun relationFromJson(obj: JsonObject): PersonaRelation? {
            val from = obj.text("from")?.trim().orEmpty()
            val to = obj.text("to")?.trim().orEmpty()
            val type = obj.text("type")?.trim().orEmpty()
            if (from.isEmpty() || to.isEmpty() || type.isEmpty()) return null
            return PersonaRelation(from = from, to = to, type = type, label = obj.text("label"))
        }

        private fun ledgerFromJson(obj: JsonObject): PersonaLedgerEntry? {
            val content = obj.text("content") ?: return null
            return PersonaLedgerEntry(
                id = obj.text("id")?.trim().orEmpty(),
                kind = obj.text("kind")?.trim().orEmpty(),
                content = content,
                eventTime = obj.long("eventTime") ?: 0L,
                recordedAt = obj.long("recordedAt") ?: 0L,
            )
        }
    }
}

/** state.json：growth（living profile slug 投影）/ mood / preferences（M3 起有值）。 */
data class PersonaStatePack(
    val growthTraits: String? = null,
    val preferences: List<String> = emptyList(),
    val mood: String? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        growthTraits?.let { put("growth", buildJsonObject { put("traits", it) }) }
        mood?.let { put("mood", it) }
        if (preferences.isNotEmpty()) {
            put("preferences", buildJsonArray { preferences.forEach { add(JsonPrimitive(it)) } })
        }
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaStatePack? {
            if (root.text("schema") != PersonaPackFormat.SCHEMA) return null
            val growth = root["growth"] as? JsonObject
            return PersonaStatePack(
                growthTraits = growth?.text("traits")?.trim()?.takeIf { it.isNotEmpty() },
                preferences = root.stringList("preferences"),
                mood = root.text("mood")?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }
}

/** skills/enabled.json：工作区工具策略的启用技能 id 引用清单（不复制正文）。 */
data class PersonaSkillsPack(val skills: List<String> = emptyList()) {
    fun toJson(): JsonObject = buildJsonObject {
        put("schema", PersonaPackFormat.SCHEMA)
        put("skills", buildJsonArray { skills.forEach { add(JsonPrimitive(it)) } })
    }

    companion object {
        fun fromJson(root: JsonObject): PersonaSkillsPack? {
            if (root.text("schema") != PersonaPackFormat.SCHEMA) return null
            return PersonaSkillsPack(skills = root.stringList("skills").filter { it.isNotBlank() })
        }
    }
}

/** 解包后的整包内存视图（assets 为相对路径 → 原始字节）。 */
data class PersonaPack(
    val persona: PersonaIdentityPack,
    val config: PersonaConfigPack? = null,
    val fragments: List<PersonaFragment> = emptyList(),
    val relationship: PersonaRelationshipPack? = null,
    val state: PersonaStatePack? = null,
    val skills: List<String> = emptyList(),
    val assets: Map<String, ByteArray> = emptyMap(),
    /** 只读归档：zip 条目名（`diary/YYYY-MM-DD.md`）→ Markdown 正文。导入不进上下文。 */
    val diaries: Map<String, String> = emptyMap(),
)

/** JSON 解析失败（格式不是合法 JSON 或 schema 不符）。 */
class PersonaPackParseException(
    val entry: String,
    reason: String,
) : IllegalStateException("persona pack entry '$entry' invalid: $reason")

internal val PackJson = Json { ignoreUnknownKeys = true }

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

private fun JsonObject.boolean(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.let { primitive ->
        when (primitive.contentOrNull) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }

private fun JsonObject.stringList(key: String): List<String> {
    val array = this[key] as? JsonArray ?: return emptyList()
    return array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
}

/** 解析单个 zip 条目为 JsonObject；JSON 非法、非对象或不可用时抛出 [PersonaPackParseException]。 */
internal fun parsePackEntry(entry: String, raw: ByteArray): JsonObject = try {
    PackJson.parseToJsonElement(raw.toString(Charsets.UTF_8)).jsonObject
} catch (error: IllegalArgumentException) {
    throw PersonaPackParseException(entry, error.message ?: "malformed JSON")
}
