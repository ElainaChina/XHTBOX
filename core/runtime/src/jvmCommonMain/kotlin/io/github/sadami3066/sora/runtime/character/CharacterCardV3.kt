package io.github.sadami3066.sora.runtime.character

import kotlinx.serialization.json.JsonObject

/**
 * Character Card V3（CCv3）模型（计划书 F6-01 / M1）。
 *
 * 只覆盖运行时会用到的字段；其余字段一律由 [CharacterCardV3.raw] 原样保留，
 * 重新序列化时按「原始对象覆盖已知字段」的方式合并，保证往返不丢未知字段。
 */
data class CharacterCardV3(
    val spec: String = SPEC_V3,
    val specVersion: String = SPEC_VERSION,
    val data: CharacterCardData,
    /** 原始 JSON 对象（含未知字段），用于无损回写。 */
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    companion object {
        const val SPEC_V3 = "chara_card_v3"
        const val SPEC_V2 = "chara_card_v2"
        const val SPEC_VERSION = "3.0"

        /** CCv3 顶层字段名，供编解码与映射层共用。 */
        const val FIELD_NAME = "name"
        const val FIELD_DESCRIPTION = "description"
        const val FIELD_PERSONALITY = "personality"
        const val FIELD_SCENARIO = "scenario"
        const val FIELD_FIRST_MES = "first_mes"
        const val FIELD_MES_EXAMPLE = "mes_example"
        const val FIELD_CREATOR_NOTES = "creator_notes"
        const val FIELD_SYSTEM_PROMPT = "system_prompt"
        const val FIELD_POST_HISTORY = "post_history_instructions"
        const val FIELD_ALTERNATE_GREETINGS = "alternate_greetings"
        const val FIELD_TAGS = "tags"
        const val FIELD_CREATOR = "creator"
        const val FIELD_CHARACTER_VERSION = "character_version"
        const val FIELD_NICKNAME = "nickname"
        const val FIELD_CHARACTER_BOOK = "character_book"
        const val FIELD_ASSETS = "assets"
    }
}

/**
 * 卡内 data 节点。字段名与 CCv3 契约一致，空值统一用空串（便于模板渲染）。
 *
 * [characterBook] 暂存不启用：世界书涉及注入预算与条目筛选，M1 只保留原始数据。
 */
data class CharacterCardData(
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMes: String = "",
    val mesExample: String = "",
    val creatorNotes: String = "",
    val systemPrompt: String = "",
    val postHistoryInstructions: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val creator: String = "",
    val characterVersion: String = "",
    val nickname: String = "",
    val characterBook: JsonObject? = null,
    val assets: List<JsonObject> = emptyList(),
) {
    /** 卡内是否带有可读人设正文（用于导入向导给出「空卡」提示）。 */
    val hasPersonaText: Boolean
        get() = description.isNotBlank() ||
            personality.isNotBlank() ||
            scenario.isNotBlank() ||
            systemPrompt.isNotBlank()
}