package io.github.sadami3066.sora.ui.chat

import io.github.sadami3066.sora.runtime.ConversationSummary

data class SessionSearchHit(
    val conversation: ConversationSummary,
    val workspaceName: String,
    val workspaceDevice: String? = null,
)
