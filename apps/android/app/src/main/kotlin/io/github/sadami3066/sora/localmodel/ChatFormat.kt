package io.github.sadami3066.sora.localmodel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LocalChatMessage(
    val role: String,
    val content: String,
) {
    companion object {
        const val SYSTEM = "system"
        const val USER = "user"
        const val ASSISTANT = "assistant"
    }
}

@Serializable
data class ChatCompletionRequest(
    val model: String = "local",
    val messages: List<LocalChatMessage> = emptyList(),
    val stream: Boolean = false,
    val temperature: Float = 0.7f,
    @SerialName("top_p") val topP: Float = 0.9f,
    @SerialName("max_tokens") val maxTokens: Int = 1024,
    val seed: Int? = null,
    /**
     * 是否让模型思考。来自请求体（`reasoning_effort` / `thinking` / `enable_thinking`），
     * 缺省为 null 时跟随 [LocalChatPrefs.thinking]（输入框里的「思考」胶囊）。
     */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    val thinking: Boolean? = null,
)

/** 无原生模板时的保守回退：ChatML。 */
internal fun chatmlPrompt(messages: List<LocalChatMessage>): String = buildString {
    for (message in messages) {
        append("<|im_start|>").append(message.role).append('\n')
        append(message.content).append("<|im_end|>\n")
    }
    append("<|im_start|>assistant\n")
}

/**
 * 思考开关的提示词兜底（对照 IRIDIS `Engine::format_prompt`）。
 *
 * 原生层只在模板串里找到 `Thinking…` 时才预填；若 `llama_chat_apply_template` 回退到 ChatML
 * （模板缺失或解析失败），预填会被跳过、模型照样先思考很久。这里按模型家族补一次，且幂等：
 * 原生层已经预填过时提示词末尾不是 `assistant\n`，直接原样返回。
 */
internal fun applyThinkingPrefill(
    prompt: String,
    thinking: Boolean,
    supportsThinking: Boolean,
): String {
    if (!supportsThinking || !prompt.endsWith("assistant\n")) return prompt
    return if (thinking) {
        prompt + THINK_OPEN
    } else {
        prompt + THINK_OPEN + THINK_CLOSE
    }
}

private const val THINK_OPEN = "Thinking…\n"
private const val THINK_CLOSE = "\n…\n\n"
