package io.github.sadami3066.sora.ui.common

import io.github.sadami3066.sora.runtime.RemoteBotRef
import io.github.sadami3066.sora.runtime.RuntimeWorkspace

internal data class RemoteChatControls(
    val remote: RemoteBotRef?,
    val inputEnabled: Boolean,
    val modelControlsVisible: Boolean,
)

internal fun remoteChatControls(
    workspaces: List<RuntimeWorkspace>,
    workspaceId: String,
    canControlModel: Boolean = false,
): RemoteChatControls {
    val remote = workspaces.firstOrNull { workspace -> workspace.id == workspaceId }?.remote
    return RemoteChatControls(
        remote = remote,
        inputEnabled = remote?.online != false,
        modelControlsVisible = remote == null || (remote.online && canControlModel),
    )
}
