package io.github.sadami3066.sora.graph

import android.content.Context
import io.github.sadami3066.sora.sdk.ai.http.HttpTransport
import io.github.sadami3066.sora.sdk.mcp.oauth.FileMcpTokenStore
import io.github.sadami3066.sora.data.LinuxSettingsStore
import io.github.sadami3066.sora.data.StorageMountStore
import io.github.sadami3066.sora.plugin.manager.PluginHostManager
import io.github.sadami3066.sora.runtime.AgentRuntimeHost
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

internal class PlatformGraphDeps(
    val appContext: Context,
    val uiContext: Context,
    val scope: CoroutineScope,
    val homeDir: File,
    val sharedStorage: StateFlow<Boolean>,
    val linuxSettings: LinuxSettingsStore,
    val storageMountStore: StorageMountStore,
    val httpTransport: HttpTransport,
    val mcpTokenStore: FileMcpTokenStore,
    val pluginManager: () -> PluginHostManager,
    val host: () -> AgentRuntimeHost,
    val syncBundledSkills: suspend () -> Unit,
)
