package io.github.sadami3066.sora.runtime

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ProviderDirectory {
    val summaries: List<ProviderSummary>

    val revision: StateFlow<Long>
        get() = STATIC_REVISION

    fun summary(providerId: String): ProviderSummary?

    fun models(providerId: String): List<ModelOption>

    fun resolveConfig(config: ModelConfig): ModelConfig

    fun sdkModel(providerId: String, modelId: String): io.github.sadami3066.sora.sdk.ai.Model?

    fun modelReference(providerId: String, modelId: String): String

    companion object {
        private val STATIC_REVISION: StateFlow<Long> = MutableStateFlow(0L).asStateFlow()
    }
}
