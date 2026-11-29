package io.github.whywood.superpi.ui.navigation.routes

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.whywood.superpi.R
import io.github.whywood.superpi.core.AppDependencies
import io.github.whywood.superpi.data.AppMode
import io.github.whywood.superpi.data.BotAvatarStore
import io.github.whywood.superpi.data.relay.RemoteCallCodes
import io.github.whywood.superpi.design.superPiColors
import io.github.whywood.superpi.remote.RemoteAdminResult
import io.github.whywood.superpi.remote.RemoteBotAdminClient
import io.github.whywood.superpi.remote.RemoteBotControlClient
import io.github.whywood.superpi.remote.RemoteControlResult
import io.github.whywood.superpi.runtime.ConversationSummary
import io.github.whywood.superpi.runtime.RuntimeWorkspace
import io.github.whywood.superpi.runtime.SuperRuntime
import io.github.whywood.superpi.runtime.host.HostAccess
import io.github.whywood.superpi.ui.chat.ChatViewModel
import io.github.whywood.superpi.ui.navigation.AppDestination
import io.github.whywood.superpi.ui.navigation.AppNavigator
import io.github.whywood.superpi.ui.sessions.ArchivedSessionsScreen
import io.github.whywood.superpi.ui.sessions.SessionSearchScreen
import io.github.whywood.superpi.ui.timers.TimerScreen
import io.github.whywood.superpi.ui.workspaces.RemoteBotSettingsScreen
import io.github.whywood.superpi.ui.workspaces.WorkspaceSettingsScreen
import kotlinx.coroutines.launch

@Composable
internal fun ArchivedRoute(
    chatViewModel: ChatViewModel,
    archived: List<ConversationSummary>,
    onOpenChat: () -> Unit,
    onBack: () -> Unit,
) {
    ArchivedSessionsScreen(
        archivedSessions = archived,
        onBack = onBack,
        onOpen = { id ->
            chatViewModel.openConversation(id)
            onOpenChat()
        },
        onRename = chatViewModel::renameSession,
        onUnarchive = { id -> chatViewModel.setSessionArchived(id, false) },
        onDelete = chatViewModel::deleteSession,
    )
}

@Composable
internal fun SearchRoute(
    chatViewModel: ChatViewModel,
    navigator: AppNavigator,
    onBack: () -> Unit,
) {
    SessionSearchScreen(
        onBack = onBack,
        loadSessions = chatViewModel::loadSearchSessions,
        onOpen = { id ->
            chatViewModel.openConversation(id)
            navigator.reset(AppDestination.Chat)
        },
    )
}

@Composable
internal fun TimersRoute(
    dependencies: AppDependencies,
    chatViewModel: ChatViewModel,
    conversationId: String?,
    appMode: AppMode,
    navigator: AppNavigator,
    onBack: () -> Unit,
) {
    val superMode = appMode == AppMode.SUPER
    TimerScreen(
        service = dependencies.timerService,
        runtime = dependencies.host,
        initialConversationId = conversationId,
        onBack = onBack,
        onOpenConversation = { sessionId ->
            when {
                sessionId == SuperRuntime.SUPER_THREAD_SESSION_ID -> navigator.reset(AppDestination.Chat)
                SuperRuntime.parseWorkerSessionId(sessionId) != null -> {
                    SuperRuntime.parseWorkerSessionId(sessionId)?.let { workerId ->
                        navigator.reset(AppDestination.Chat)
                        navigator.push(AppDestination.WorkerMonitor(workerId))
                    }
                }
                else -> {
                    chatViewModel.openConversationById(sessionId)
                    navigator.reset(AppDestination.Chat)
                }
            }
        },
        superRuntime = dependencies.superRuntime,
        superMode = superMode,
    )
}

@Composable
internal fun WorkspaceSettingsRoute(
    dependencies: AppDependencies,
    navigator: AppNavigator,
    workspaces: List<RuntimeWorkspace>,
    workspaceId: String,
    configuredProviderIds: Set<String> = emptySet(),
    globalModelConfig: io.github.whywood.superpi.runtime.ModelConfig = io.github.whywood.superpi.runtime.ModelConfig(),
    onUpdateProfile: (String, String?, String?) -> Unit,
    onUpdateDefaultModel: (String, io.github.whywood.superpi.runtime.ModelConfig?) -> Unit = { _, _ -> },
    onRenameWorkspace: (String, String) -> Unit,
    onBack: () -> Unit,
) {
    val workspace = workspaces.firstOrNull { it.id == workspaceId }
    val context = LocalContext.current
    val darkTheme = superPiColors().dark
    val botAvatars = remember { BotAvatarStore(context) }
    val scope = rememberCoroutineScope()
    val hostState by dependencies.hostAccess.state.collectAsStateWithLifecycle()
    val remoteDevices by dependencies.remoteTransport.devices.collectAsStateWithLifecycle()
    val screenToolsReady = hostState.effective == HostAccess.ADB || hostState.effective == HostAccess.ROOT
    if (workspace == null) {
        LaunchedEffect(workspaceId) { navigator.pop() }
        return
    }
    val remote = workspace.remote
    if (remote != null) {
        val offlineMsg = stringResource(R.string.drawer_remote_device_offline)
        val upgradeMsg = stringResource(R.string.drawer_remote_peer_upgrade)
        val timeoutMsg = stringResource(R.string.drawer_remote_timeout)
        val failedMsg = stringResource(R.string.drawer_remote_action_failed)
        fun localizeError(code: String, message: String): String = when (code) {
            RemoteCallCodes.NOT_CONNECTED,
            RemoteCallCodes.DISCONNECTED,
            "device_offline",
            -> offlineMsg
            "capability_unavailable" -> upgradeMsg
            RemoteCallCodes.TIMEOUT -> timeoutMsg
            else -> message.takeIf { it.isNotBlank() } ?: failedMsg
        }
        val peerDevice = remoteDevices.firstOrNull { it.deviceId == remote.deviceId }
        val isAndroidPeer = peerDevice?.platform?.trim()?.equals("android", ignoreCase = true) == true
        val supportsBotManage = dependencies.remoteTransport.supportsPeerCapability(
            remote.deviceId,
            RemoteBotAdminClient.CAP_BOT_MANAGE,
        )
        val supportsBotCapabilities = dependencies.remoteTransport.supportsPeerCapability(
            remote.deviceId,
            RemoteBotControlClient.CAP_BOT_CAPABILITIES,
        )
        val supportsBotControls = dependencies.remoteTransport.supportsPeerCapability(
            remote.deviceId,
            RemoteBotControlClient.CAP_BOT_CONTROLS,
        )
        val existingNamesOnDevice = remember(workspaces, workspace.id, remote.deviceId) {
            workspaces
                .filter { it.id != workspace.id && it.remote?.deviceId == remote.deviceId }
                .map { it.name }
        }
        RemoteBotSettingsScreen(
            workspace = workspace,
            existingNamesOnDevice = existingNamesOnDevice,
            supportsBotManage = supportsBotManage,
            supportsBotCapabilities = supportsBotCapabilities,
            supportsBotControls = supportsBotControls,
            isAndroidPeer = isAndroidPeer,
            syncEvents = dependencies.remoteTransport.syncEvents,
            onUpdateRemoteBot = { name, intro, clearIntro, avatarDataUrl, clearAvatar ->
                when (
                    val res = dependencies.remoteBotAdminClient.updateBot(
                        deviceId = remote.deviceId,
                        botId = remote.botId,
                        name = name,
                        avatarDataUrl = avatarDataUrl,
                        clearAvatar = clearAvatar,
                        intro = intro,
                        clearIntro = clearIntro,
                    )
                ) {
                    is RemoteAdminResult.Ok -> Result.success(Unit)
                    is RemoteAdminResult.Error ->
                        Result.failure(IllegalStateException(localizeError(res.code, res.message)))
                }
            },
            loadCapabilities = {
                when (val res = dependencies.remoteBotControlClient.getCapabilities(remote.deviceId, remote.botId)) {
                    is RemoteControlResult.Ok -> Result.success(res.value)
                    is RemoteControlResult.Error ->
                        Result.failure(IllegalStateException(localizeError(res.code, res.message)))
                }
            },
            saveCapabilities = { nextPolicy ->
                when (
                    val res = dependencies.remoteBotControlClient.setCapabilities(
                        remote.deviceId,
                        remote.botId,
                        nextPolicy,
                    )
                ) {
                    is RemoteControlResult.Ok -> Result.success(res.value)
                    is RemoteControlResult.Error ->
                        Result.failure(IllegalStateException(localizeError(res.code, res.message)))
                }
            },
            loadInstructions = {
                when (val res = dependencies.remoteBotControlClient.readInstructions(remote.deviceId, remote.botId)) {
                    is RemoteControlResult.Ok -> Result.success(res.value.content)
                    is RemoteControlResult.Error ->
                        Result.failure(IllegalStateException(localizeError(res.code, res.message)))
                }
            },
            saveInstructions = { content ->
                when (val res = dependencies.remoteBotControlClient.writeInstructions(remote.deviceId, remote.botId, content)) {
                    is RemoteControlResult.Ok -> {
                        Toast.makeText(context, R.string.agents_doc_remote_saved, Toast.LENGTH_SHORT).show()
                        Result.success(res.value.content)
                    }
                    is RemoteControlResult.Error ->
                        Result.failure(IllegalStateException(localizeError(res.code, res.message)))
                }
            },
            onBack = onBack,
        )
        return
    }
    WorkspaceSettingsScreen(
        workspace = workspace,
        skillRepository = dependencies.skillRepository,
        agentDocStore = dependencies.agentDocStore,
        workspaceToolPolicies = dependencies.workspaceToolPolicies,
        pluginManager = dependencies.pluginManager,
        mcpConfigStore = dependencies.mcpConfigStore,
        providerCatalog = dependencies.providerCatalog,
        configuredProviderIds = configuredProviderIds,
        globalModelConfig = globalModelConfig,
        existingNames = workspaces.filterNot { it.id == workspaceId }.map { it.name },
        screenToolsReady = screenToolsReady,
        onRename = { name -> onRenameWorkspace(workspaceId, name) },
        onUpdateDefaultModel = { model -> onUpdateDefaultModel(workspaceId, model) },
        onAvatarPicked = { bitmap ->
            scope.launch {
                val previous = workspace.avatar
                val path = if (bitmap == null) null else botAvatars.save(bitmap)
                if (bitmap == null || path != null) {
                    onUpdateProfile(workspaceId, path, workspace.intro)
                    botAvatars.delete(previous)
                }
            }
        },
        onPresetAvatarPicked = { presetId ->
            scope.launch {
                val previous = workspace.avatar
                val path = botAvatars.savePreset(context, presetId, darkTheme)
                if (path != null) {
                    onUpdateProfile(workspaceId, path, workspace.intro)
                    if (previous != path) botAvatars.delete(previous)
                }
            }
        },
        onIntroChange = { intro ->
            onUpdateProfile(workspaceId, workspace.avatar, intro.trim().takeIf { it.isNotEmpty() })
        },
        onBack = onBack,
    )
}
