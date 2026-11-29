package io.github.sadami3066.sora.plugin.host.events

import io.github.sadami3066.sora.sdk.agent.AgentToolResult
import io.github.sadami3066.sora.sdk.ai.Content
import io.github.sadami3066.sora.sdk.ai.ImageContent
import io.github.sadami3066.sora.sdk.ai.TextContent
import io.github.sadami3066.sora.plugin.api.FileRefBlock
import io.github.sadami3066.sora.plugin.api.ImageBlock
import io.github.sadami3066.sora.plugin.api.PluginToolResult
import io.github.sadami3066.sora.plugin.api.TextBlock
import io.github.sadami3066.sora.plugin.api.ToolBlock
import io.github.sadami3066.sora.plugin.api.fileRefBlock
import io.github.sadami3066.sora.plugin.api.imageBlock
import io.github.sadami3066.sora.plugin.api.richResult
import io.github.sadami3066.sora.plugin.api.textBlock
import io.github.sadami3066.sora.plugin.api.textResult
import io.github.sadami3066.sora.runtime.ToolResultDetails
import io.github.sadami3066.sora.runtime.ToolResultPayload
import io.github.sadami3066.sora.runtime.fileRefDisplayText
import java.util.Base64
import kotlinx.serialization.json.JsonObject

internal fun AgentToolResult.toPluginToolResult(): PluginToolResult {
    val blocks = content.map { item -> item.toToolBlock() }
    val details = details as? JsonObject
    val failed = isError == true
    val single = blocks.singleOrNull()
    return if (single is TextBlock) {
        textResult(single.text, details, isError = failed)
    } else {
        richResult(blocks, details, isError = failed)
    }
}

internal fun PluginToolResult.toAgentToolResult(): AgentToolResult {
    val text = text
    return if (text != null) {
        AgentToolResult(
            content = listOf(TextContent(text)),
            details = details,
            isError = isError.takeIf { it },
        )
    } else {
        AgentToolResult(
            content = blocks.map { block -> block.toContent() },
            details = details.withFileRefs(blocks.filterIsInstance<FileRefBlock>()),
            isError = isError.takeIf { it },
        )
    }
}

private fun JsonObject?.withFileRefs(fileRefs: List<FileRefBlock>): JsonObject? {
    if (fileRefs.isEmpty()) return this
    val base = this ?: JsonObject(emptyMap())
    val encoded = ToolResultDetails.encodeFileRefs(
        fileRefs.map { fileRef -> ToolResultPayload.Block.FileRef(fileRef.path, fileRef.mimeType) },
    )
    return JsonObject(base + (ToolResultDetails.FILE_REFS_KEY to encoded))
}

private fun Content.toToolBlock(): ToolBlock = when (this) {
    is TextContent -> textBlock(text)
    is ImageContent -> imageBlock(
        data = runCatching { Base64.getDecoder().decode(data) }.getOrDefault(ByteArray(0)),
        mimeType = mimeType,
    )

    else -> textBlock(toString())
}

private fun ToolBlock.toContent(): Content = when (this) {
    is TextBlock -> TextContent(text)
    is ImageBlock -> ImageContent(
        data = Base64.getEncoder().encodeToString(data),
        mimeType = mimeType,
    )

    is FileRefBlock -> TextContent(fileRefDisplayText(path, mimeType))

    else -> TextContent(toString())
}
