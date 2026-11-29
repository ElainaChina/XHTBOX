package io.github.sadami3066.sora.plugin.host.ui

import io.github.sadami3066.sora.plugin.api.CustomMessageSlotState
import io.github.sadami3066.sora.plugin.api.PluginToolResult
import io.github.sadami3066.sora.plugin.api.ToolCardSlotState
import kotlinx.serialization.json.JsonObject

internal data class HostToolCardSlotState(
    override val callId: String,
    override val toolName: String,
    override val args: JsonObject,
    override val result: PluginToolResult? = null,
) : ToolCardSlotState

internal data class HostCustomMessageSlotState(
    override val messageId: String,
    override val customType: String,
    override val payload: JsonObject,
) : CustomMessageSlotState
