package io.github.sadami3066.sora.voice

/**
 * 「说完判定」策略（F6-04 / M4）。
 *
 * 现状：`ContinuousVoiceSession` 在 `onEndOfSpeech` 时什么都不做，停止靠 `VOICE_STOP_TIMEOUT_MS = 1200ms`
 * 的定时器（见 [ContinuousVoiceSession]），所以两段式判定可以在停止之前插入，不需要改识别器。
 *
 * 这里只放纯逻辑：提示词、判定解析、超时决策；模型调用由上层注入，失败按 END 回退旧行为。
 * 不改 `VOICE_STOP_TIMEOUT_MS` 本身，保留它作为第一段静默阈值。
 */
object VoiceEndJudge {
    /** 判定为 WAIT 后再等多久。 */
    const val WAIT_EXTEND_MS = 3_000L

    /** 从首次静默开始的总上限，超过直接收尾。 */
    const val MAX_WAIT_MS = 10_000L

    enum class Verdict {
        /** 说完了，立刻停止并提交转写。 */
        END,

        /** 话没说完，再等 [WAIT_EXTEND_MS]。 */
        WAIT,

        /** 模型没给出可用回答，按旧行为处理（等同 END）。 */
        UNKNOWN,
        ;

        val shouldExtend: Boolean get() = this == WAIT
    }

    fun prompt(partial: String, languageTag: String? = null): String = buildString {
        appendLine("你是语音输入的「说完判定」模块，只输出一个英文单词。")
        appendLine("判断下面这段实时转写是否已经表达完整：")
        appendLine("- 句子被截断、缺少宾语、以连接词结尾（and / but / 因为 / 所以 / 然后）→ 输出 WAIT")
        appendLine("- 语义完整、以句号或明确结束语收尾 → 输出 END")
        appendLine("- 无法判断 → 输出 END")
        if (!languageTag.isNullOrBlank()) appendLine("语言：$languageTag")
        appendLine()
        appendLine("转写：")
        appendLine(partial.trim().take(600))
        append("只输出 END 或 WAIT。")
    }

    fun parse(reply: String?): Verdict {
        val normalized = reply.orEmpty().trim().uppercase()
        if (normalized.isEmpty()) return Verdict.UNKNOWN
        // 允许模型带回显或标点，取第一个命中的关键字。
        val waitIndex = normalized.indexOf("WAIT")
        val endIndex = normalized.indexOf("END")
        return when {
            waitIndex >= 0 && (endIndex < 0 || waitIndex < endIndex) -> Verdict.WAIT
            endIndex >= 0 -> Verdict.END
            else -> Verdict.UNKNOWN
        }
    }

    /**
     * 判定后应等待的毫秒数；null 表示立刻停止。
     * @param elapsedSinceFirstSilence 从第一次静默到现在的毫秒数。
     */
    fun waitMillis(verdict: Verdict, elapsedSinceFirstSilence: Long): Long? {
        if (!verdict.shouldExtend) return null
        val remaining = MAX_WAIT_MS - elapsedSinceFirstSilence.coerceAtLeast(0L)
        if (remaining <= 0L) return null
        return minOf(WAIT_EXTEND_MS, remaining)
    }

    /** 唤醒词归一化：小写、去空白与标点，便于纯文本匹配（不引入声学模型）。 */
    fun normalize(text: String): String =
        text.lowercase().replace(Regex("[\\s\\p{Punct}，。！？、；：“”‘’（）【】]"), "")

    fun matches(utterance: String, wakeWord: String): Boolean {
        val word = normalize(wakeWord)
        if (word.isEmpty()) return false
        return normalize(utterance).contains(word)
    }
}