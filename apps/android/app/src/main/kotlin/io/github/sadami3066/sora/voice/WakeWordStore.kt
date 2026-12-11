package io.github.sadami3066.sora.voice

import android.content.Context

/**
 * 每 Bot 一个唤醒词（F6-04 / M4）。
 *
 * 存 SharedPreferences 而不是 `RuntimeWorkspace`：Workspace 记录在 runtime 库里，加字段要走一次
 * 数据库迁移；唤醒词是纯本地开关，放 prefs 可以随版本回滚而不动数据。
 */
class WakeWordStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun wordFor(workspaceId: String): String? =
        prefs.getString(key(workspaceId), null)?.takeIf { it.isNotBlank() }

    /** 同一个发音只允许一个 Bot 占用；冲突时返回 false，由 UI 让用户换词或指定应答者。 */
    fun setWord(workspaceId: String, word: String): Boolean {
        val trimmed = word.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) return false
        val normalized = VoiceEndJudge.normalize(trimmed)
        if (normalized.isEmpty()) return false
        val conflict = allWords().any { (id, existing) ->
            id != workspaceId && VoiceEndJudge.normalize(existing) == normalized
        }
        if (conflict) return false
        prefs.edit().putString(key(workspaceId), trimmed).apply()
        return true
    }

    fun clear(workspaceId: String) {
        prefs.edit().remove(key(workspaceId)).apply()
    }

    /** 命中后用于判断是否需要让用户指定应答者。 */
    fun owners(utterance: String): List<String> =
        allWords().filterValues { word -> VoiceEndJudge.matches(utterance, word) }.keys.toList()

    private fun allWords(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) ->
            val id = key.removePrefix(PREFIX)
            val word = value as? String
            if (id.isBlank() || word.isNullOrBlank()) null else id to word
        }.toMap()

    private fun key(workspaceId: String): String = "$PREFIX$workspaceId"

    private companion object {
        const val PREFS_NAME = "voice_wake_words"
        const val PREFIX = "wake:"
        const val MAX_LENGTH = 12
    }
}