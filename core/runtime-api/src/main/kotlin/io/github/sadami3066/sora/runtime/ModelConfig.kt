package io.github.sadami3066.sora.runtime

data class ModelConfig(
    val providerId: String = ProviderDefaults.DEFAULT_PROVIDER_ID,
    val modelId: String = ProviderDefaults.DEFAULT_MODEL_ID,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF,
)
