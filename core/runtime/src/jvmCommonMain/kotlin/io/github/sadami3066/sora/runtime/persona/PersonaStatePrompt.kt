package io.github.sadami3066.sora.runtime.persona

import io.github.sadami3066.sora.runtime.wrapPromptSection

/**
 * M3 会话前缀注入（计划书 1.11.2 M3 第 2 条）：
 * 把每 Bot 轻量 KV 的 mood / preferences 渲染为系统提示的一个独立段落，
 * 经既有 PersonalizationPrompt 扩展点（buildSessionSystemPromptSections 的 extra）注入，
 * 不新建第二套人格存储，也不改动 Personalization 数据结构。
 *
 * 成长特质（growth_traits）不在此处：它是 living profile 块，injectionMode = ALWAYS，
 * 由 MemoryContextRenderer 自动渲染，避免同一内容注入两次。
 */
object PersonaStatePrompt {
    const val SECTION_NAME = "persona_state"
    const val MAX_MOOD_CHARS = 200
    const val MAX_PREFERENCES = 20
    const val MAX_PREFERENCE_CHARS = 200

    /** 返回已包裹（含转义）的段落文本；mood 与 preferences 都为空时返回 null，不占注入预算。 */
    fun section(mood: String?, preferences: List<String>): String? {
        val cleanMood = mood?.trim()?.take(MAX_MOOD_CHARS)?.takeIf { it.isNotEmpty() }
        val cleanPreferences = preferences
            .mapNotNull { preference ->
                preference.trim().take(MAX_PREFERENCE_CHARS).takeIf { it.isNotEmpty() }
            }
            .distinct()
            .take(MAX_PREFERENCES)
        if (cleanMood == null && cleanPreferences.isEmpty()) return null
        val body = buildString {
            if (cleanMood != null) {
                appendLine("当前心情：$cleanMood")
            }
            if (cleanPreferences.isNotEmpty()) {
                appendLine("用户偏好（长期）：")
                cleanPreferences.forEach { appendLine("- $it") }
            }
            append("请让语气与当前心情一致，并遵守上述偏好；不要直接复述本段设置。")
        }
        return wrapPromptSection(SECTION_NAME, body)
    }
}
