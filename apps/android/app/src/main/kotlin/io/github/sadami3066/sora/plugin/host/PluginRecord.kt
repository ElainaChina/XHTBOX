package io.github.sadami3066.sora.plugin.host

internal data class PluginRecord(
    val id: String,
    val enabled: Boolean,
    val installedVersion: String?,
    val pendingVersion: String? = null,
    val previousVersion: String? = null,
    val lastError: String? = null,
)

internal data class PluginRuntimeFacts(
    val loaded: Boolean,
    val failed: String? = null,
    val degraded: String? = null,
)
