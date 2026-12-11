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
