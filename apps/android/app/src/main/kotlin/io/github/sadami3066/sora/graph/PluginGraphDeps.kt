package io.github.sadami3066.sora.graph

import android.content.Context
import io.github.sadami3066.sora.adb.AdbBootstrap
import io.github.sadami3066.sora.arrange.ArrangeCalendarGateway
import io.github.sadami3066.sora.data.CustomProviderStore
import io.github.sadami3066.sora.data.HostFiles
import io.github.sadami3066.sora.data.update.UpdateInstaller
import io.github.sadami3066.sora.host.AppHostAccessController
import io.github.sadami3066.sora.runtime.ProviderCatalog
import io.github.sadami3066.sora.runtime.SdkCredentialStore
import io.github.sadami3066.sora.sdk.mcp.oauth.FileMcpTokenStore
import io.github.sadami3066.sora.shell.RootShell
import io.github.sadami3066.sora.web.WebProvider
import io.github.sadami3066.sora.sdk.ai.http.HttpTransport
import io.github.sadami3066.sora.plugin.PluginStrings
import io.github.sadami3066.sora.plugin.host.services.PluginBusImpl
import io.github.sadami3066.sora.vscreen.VirtualScreenFeature
import io.github.sadami3066.sora.runtime.AgentRuntimeHost
import io.github.sadami3066.sora.runtime.EncryptedSecretStore
import io.github.sadami3066.sora.runtime.GoalService
import io.github.sadami3066.sora.runtime.InstallationIdStore
import io.github.sadami3066.sora.runtime.JobRegistry
import io.github.sadami3066.sora.runtime.McpConfigStore
import io.github.sadami3066.sora.runtime.McpPluginBridge
import io.github.sadami3066.sora.runtime.McpServerProbe
import io.github.sadami3066.sora.runtime.TimerService
import io.github.sadami3066.sora.runtime.MiniappAgentService
import io.github.sadami3066.sora.runtime.MiniappStore
import io.github.sadami3066.sora.runtime.host.HostEnvironmentProvider
import io.github.sadami3066.sora.screen.ScreenController
import io.github.sadami3066.sora.shell.LinuxEnvironment
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

internal class PluginGraphDeps(
    val appContext: Context,
    val uiContext: Context,
    val scope: CoroutineScope,
    val agentDir: File,
    val homeDir: File,
    val pluginStrings: PluginStrings,
    val host: AgentRuntimeHost,
    val installationId: InstallationIdStore,
    val linuxEnvironment: LinuxEnvironment,
    val hostEnvironment: HostEnvironmentProvider,
    val secretStore: EncryptedSecretStore,
    val httpTransport: HttpTransport,
    val activeSessionId: MutableStateFlow<String?>,
    val pluginBus: PluginBusImpl,
    val mcpConfigStore: McpConfigStore,
    val mcpServerProbe: McpServerProbe,
    val miniappStore: MiniappStore,
    val miniappAgentService: () -> MiniappAgentService,
    val jobRegistry: () -> JobRegistry,
    val timerService: () -> TimerService,
    val goalService: () -> GoalService,
    val virtualScreenFeature: () -> VirtualScreenFeature,
    val pluginScreenController: () -> ScreenController,
    val pluginMainScreenController: () -> ScreenController,
    val mcpPluginBridge: () -> McpPluginBridge,
    val hostFiles: HostFiles,
    val arrangeCalendar: ArrangeCalendarGateway,
    val webProvider: WebProvider,
    val credentials: SdkCredentialStore,
    val customProviderStore: CustomProviderStore,
    val providerCatalog: ProviderCatalog,
    val mcpTokenStore: FileMcpTokenStore,
    val rootShell: RootShell,
    val adbBridge: AdbBootstrap,
    val hostAccess: AppHostAccessController,
    val updateInstaller: UpdateInstaller,
)
