package io.github.sadami3066.sora.plugin.manager

import java.io.File

data class ExternalInspectionUi(
    val file: File,
    val pluginId: String,
    val name: String,
    val version: String,
    val size: Long,
    val sha256: String,
    val publisherName: String,
    val publisherKeyId: String,
    val trusted: Boolean,
    val provides: io.github.sadami3066.sora.plugin.api.Provides,
    val capabilities: Set<String>,
    val permissions: List<String> = emptyList(),
    val components: List<String> = emptyList(),
    val error: String?,
)

data class ExternalInstallUi(
    val success: Boolean,
    val error: String?,
    val requiresConfirmation: Boolean = false,
    val restartRequired: Boolean = false,
)
