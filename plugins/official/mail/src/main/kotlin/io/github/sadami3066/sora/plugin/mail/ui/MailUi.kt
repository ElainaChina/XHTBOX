package io.github.sadami3066.sora.plugin.mail.ui

import androidx.compose.runtime.Composable
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.PluginUiContributions
import io.github.sadami3066.sora.plugin.api.SlotBinding
import io.github.sadami3066.sora.plugin.api.ToolResultRenderer
import io.github.sadami3066.sora.plugin.api.ToolResultRendererContributor
import io.github.sadami3066.sora.plugin.api.ToolResultSource
import io.github.sadami3066.sora.plugin.api.ToolResultState
import io.github.sadami3066.sora.plugin.api.localizedText
import io.github.sadami3066.sora.plugin.api.pluginPage
import io.github.sadami3066.sora.plugin.api.toolResultMatch
import io.github.sadami3066.sora.plugin.api.toolResultRenderer
import io.github.sadami3066.sora.plugin.mail.MailRepository

internal fun mailUi(host: PluginHost, repository: MailRepository): PluginUiContributions =
    object : PluginUiContributions, ToolResultRendererContributor {
        override val bindings: List<SlotBinding> = emptyList()

        override val toolResultRenderers: List<ToolResultRenderer> = listOf(
            mailRenderer("mail-search", "mail_search") { state -> MailSearchChatCard(host = host, state = state) },
            mailRenderer("mail-draft", "mail_draft") { state ->
                MailDraftChatCard(host = host, repository = repository, state = state)
            },
            mailRenderer("mail-read", "mail_read") { state -> MailReadChatCard(host = host, state = state) },
        )

        override val pages = listOf(
            pluginPage(
                id = "mail",
                title = localizedText(default = "邮箱", zh = "邮箱", en = "Mail"),
                content = { MailPage(host, repository) },
            ),
        )
    }

private fun mailRenderer(
    id: String,
    tool: String,
    content: @Composable (ToolResultState) -> Unit,
): ToolResultRenderer = toolResultRenderer(
    id = id,
    match = toolResultMatch(source = ToolResultSource.PLUGIN, tool = tool),
    priority = 20,
    content = content,
)
