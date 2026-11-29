package io.github.sadami3066.sora.ui.common.chat

import io.github.sadami3066.sora.runtime.AssistantMessage

private const val RAW_ERROR_MAX_CHARS = 300

internal fun AssistantMessage.localizedRunError(localize: (String?) -> String): AssistantMessage =
    rawError?.let { raw -> copy(error = localize(raw)) } ?: this

internal fun rawErrorDetails(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    return text.take(RAW_ERROR_MAX_CHARS).takeIf { it.isNotBlank() }
}
