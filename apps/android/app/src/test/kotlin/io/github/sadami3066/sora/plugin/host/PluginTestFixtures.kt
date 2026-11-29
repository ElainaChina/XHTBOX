package io.github.sadami3066.sora.plugin.host

import io.github.sadami3066.sora.plugin.api.SoraPlugin
import io.github.sadami3066.sora.plugin.api.PluginAvailability
import io.github.sadami3066.sora.plugin.api.PluginCapability
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.PluginManifest
import io.github.sadami3066.sora.plugin.api.PluginTool
import io.github.sadami3066.sora.plugin.api.PluginToolCall
import io.github.sadami3066.sora.plugin.api.PluginToolResult
import io.github.sadami3066.sora.plugin.api.available
import io.github.sadami3066.sora.plugin.api.pluginTool
import io.github.sadami3066.sora.plugin.api.textResult
import io.github.sadami3066.sora.plugin.host.external.HostPluginManifest
import io.github.sadami3066.sora.plugin.host.external.hostLocalizedText
import kotlinx.serialization.json.JsonObject
import io.github.sadami3066.sora.plugin.api.contributions

internal class TestPlugin : SoraPlugin {
    override suspend fun availability(host: PluginHost): PluginAvailability = available()
}

internal fun testDescriptorManifest(
    id: String,
    version: String = "1.0.0",
): io.github.sadami3066.sora.plugin.host.external.HostPluginManifest = io.github.sadami3066.sora.plugin.host.external.HostPluginManifest(
    id = id,
    version = version,
    name = hostLocalizedText(mapOf("default" to id, "en" to "name of $id")),
    summary = hostLocalizedText("summary of $id"),
    capabilities = PluginCapability.ALL.toSet(),
)

internal fun testTool(
    name: String,
    execute: suspend (PluginToolCall) -> PluginToolResult = { textResult("ok") },
): PluginTool = pluginTool(
    name = name,
    description = "description of $name",
    parameters = JsonObject(emptyMap()),
    execute = execute,
)

internal fun testDescriptor(
    id: String,
    phase: PluginPhase = PluginPhase.ACTIVE,
    contributions: PluginContributions = PluginContributions.Empty,
): PluginDescriptor = PluginDescriptor(
    manifest = testDescriptorManifest(id),
    phase = phase,
    contributions = contributions,
)
