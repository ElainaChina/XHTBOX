package io.github.sadami3066.sora.ui.navigation.routes

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.core.AppDependencies
import io.github.sadami3066.sora.data.AppMode
import io.github.sadami3066.sora.data.BotAvatarStore
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.data.log.Telemetry
import io.github.sadami3066.sora.data.live2d.Live2DModelStore
import io.github.sadami3066.sora.data.persona.BotStateStore
import io.github.sadami3066.sora.data.persona.PersonaPackExporter
import io.github.sadami3066.sora.data.persona.PersonaPackImportCoordinator
import io.github.sadami3066.sora.data.persona.PersonaPackImportException
import io.github.sadami3066.sora.data.relay.RemoteCallCodes
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.remote.RemoteAdminResult
import io.github.sadami3066.sora.remote.RemoteBotAdminClient
import io.github.sadami3066.sora.remote.RemoteBotControlClient
import io.github.sadami3066.sora.remote.RemoteControlResult
import io.github.sadami3066.sora.runtime.ConversationSummary
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.SuperRuntime
import io.github.sadami3066.sora.runtime.host.HostAccess
import io.github.sadami3066.sora.ui.chat.ChatViewModel
import io.github.sadami3066.sora.ui.common.shareChooser
import io.github.sadami3066.sora.ui.navigation.AppDestination
import io.github.sadami3066.sora.ui.navigation.AppNavigator
import io.github.sadami3066.sora.ui.sessions.ArchivedSessionsScreen
import io.github.sadami3066.sora.ui.sessions.SessionSearchScreen
import io.github.sadami3066.sora.ui.timers.TimerScreen
import io.github.sadami3066.sora.ui.workspaces.PersonaImportScreen
import io.github.sadami3066.sora.ui.workspaces.Live2DModelScreen
import io.github.sadami3066.sora.ui.workspaces.RemoteBotSettingsScreen
import io.github.sadami3066.sora.ui.workspaces.WorkspaceSettingsScreen
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    globalModelConfig: io.github.sadami3066.sora.runtime.ModelConfig = io.github.sadami3066.sora.runtime.ModelConfig(),
    onUpdateProfile: (String, String?, String?) -> Unit,
    onUpdateDefaultModel: (String, io.github.sadami3066.sora.runtime.ModelConfig?) -> Unit = { _, _ -> },
    onRenameWorkspace: (String, String) -> Unit,
    onBack: () -> Unit,
) {
    val workspace = workspaces.firstOrNull { it.id == workspaceId }
    val context = LocalContext.current
    val darkTheme = soraColors().dark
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
    // M1 人格包导出（F5-02a）：生成 persona/v1 zip 到 cache/export 后走系统分享
    val botStateStore = remember(context) { BotStateStore(File(context.filesDir, BotStateStore.DIR)) }
    val personaExporter = remember(dependencies) {
        PersonaPackExporter(
            memory = dependencies.memory,
            workspaceToolPolicies = dependencies.workspaceToolPolicies,
            skillRepository = dependencies.skillRepository,
            pluginManager = dependencies.pluginManager,
            mcpConfigStore = dependencies.mcpConfigStore,
            botStateStore = botStateStore,
        )
    }
    var personaExporting by remember { mutableStateOf(false) }
    fun exportPersonaPack() {
        if (personaExporting) return
        personaExporting = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    personaExporter.export(workspace, File(context.cacheDir, "export"))
                }
            }
            personaExporting = false
            result.onSuccess { file ->
                Telemetry.track(Telemetry.Event.PERSONA_PACK_EXPORT, mapOf("Bot" to workspace.name))
                val shared = runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        shareChooser(context, intent, context.getString(R.string.persona_pack_export_title)),
                    )
                    true
                }.getOrElse { false }
                if (!shared) {
                    AppLog.error(
                        LogEvent.Module.BOT,
                        "XHT-BOT-0102",
                        "人格包分享失败",
                        mapOf("Bot" to workspace.name),
                    )
                    file.delete()
                    Toast.makeText(context, R.string.persona_pack_export_failed, Toast.LENGTH_SHORT).show()
                }
            }.onFailure { error ->
                AppLog.error(
                    LogEvent.Module.BOT,
                    "XHT-BOT-0101",
                    "人格包导出失败",
                    mapOf(
                        "Bot" to workspace.name,
                        "异常" to "${error.javaClass.simpleName}: ${error.message}",
                    ),
                    throwable = error,
                )
                Toast.makeText(context, R.string.persona_pack_export_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    WorkspaceSettingsScreen(
        workspace = workspace,
        skillRepository = dependencies.skillRepository,
        agentDocStore = dependencies.agentDocStore,
        workspaceToolPolicies = dependencies.workspaceToolPolicies,
        pluginManager = dependencies.pluginManager,
        mcpConfigStore = dependencies.mcpConfigStore,
        botStateStore = botStateStore,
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
        onExportPersonaPack = { exportPersonaPack() },
        onImportPersonaPack = { navigator.push(AppDestination.PersonaImport(workspace.id)) },
        onOpenLive2D = { navigator.push(AppDestination.Live2DModel(workspace.id)) },
        onBack = onBack,
    )
}

/** M4 Live2D 立绘页：资产通道与渲染都在应用私有目录，路由只注入 store。 */
@Composable
internal fun Live2DModelRoute(
    workspaces: List<RuntimeWorkspace>,
    workspaceId: String,
    onBack: () -> Unit,
) {
    val workspace = workspaces.firstOrNull { it.id == workspaceId }
    if (workspace == null || workspace.remote != null) {
        LaunchedEffect(workspaceId) { onBack() }
        return
    }
    val context = LocalContext.current
    val store = remember(context) { Live2DModelStore(File(context.filesDir, Live2DModelStore.DIR)) }
    Live2DModelScreen(
        workspace = workspace,
        store = store,
        onBack = onBack,
    )
}

/**
 * M2 人格包导入向导路由：构造协调器（校验 → 快照 → 写入），UI 只负责选择与展示。
 * 远程 Bot 不支持导入（与导出入口一致），直接退回。
 */
@Composable
internal fun PersonaImportRoute(
    dependencies: AppDependencies,
    navigator: AppNavigator,
    workspaces: List<RuntimeWorkspace>,
    workspaceId: String,
    onBack: () -> Unit,
) {
    val workspace = workspaces.firstOrNull { it.id == workspaceId }
    if (workspace == null || workspace.remote != null) {
        LaunchedEffect(workspaceId) { navigator.pop() }
        return
    }
    val context = LocalContext.current
    val botStateStore = remember(context) { BotStateStore(File(context.filesDir, BotStateStore.DIR)) }
    val coordinator = remember(dependencies, workspace.id) {
        PersonaPackImportCoordinator(
            memory = dependencies.memory,
            workspaceToolPolicies = dependencies.workspaceToolPolicies,
            skillRepository = dependencies.skillRepository,
            pluginManager = dependencies.pluginManager,
            mcpConfigStore = dependencies.mcpConfigStore,
            memoryPreferences = dependencies.memoryPreferences,
            workspaces = dependencies.host,
            snapshotExporter = PersonaPackExporter(
                memory = dependencies.memory,
                workspaceToolPolicies = dependencies.workspaceToolPolicies,
                skillRepository = dependencies.skillRepository,
                pluginManager = dependencies.pluginManager,
                mcpConfigStore = dependencies.mcpConfigStore,
                botStateStore = botStateStore,
            ),
            botStateStore = botStateStore,
        )
    }

    PersonaImportScreen(
        workspace = workspace,
        onPreview = { uri ->
            withContext(Dispatchers.IO) {
                val inbound = File(File(context.cacheDir, "persona-import"), "incoming-$workspaceId.zip")
                inbound.parentFile?.mkdirs()
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        inbound.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw PersonaPackImportException("file_unreadable", "无法打开所选文件")
                }.getOrThrow()
                coordinator.preview(inbound)
            }
        },
        onApply = { pack, target, selections ->
            runCatching {
                withContext(Dispatchers.IO) {
                    coordinator.apply(pack, target, selections, context.cacheDir)
                }
            }.onSuccess { imported ->
                Telemetry.track(
                    Telemetry.Event.PERSONA_PACK_IMPORT,
                    mapOf(
                        "Bot" to imported.workspaceName,
                        "记忆" to imported.report.importedEventCount.toString(),
                        "关系" to imported.report.importedRelationCount.toString(),
                    ),
                )
            }.onFailure { error ->
                AppLog.error(
                    LogEvent.Module.BOT,
                    "XHT-BOT-0103",
                    "人格包导入失败",
                    mapOf(
                        "Bot" to workspace.name,
                        "异常" to "${error.javaClass.simpleName}: ${error.message}",
                    ),
                    throwable = error,
                )
            }.getOrThrow()
        },
        onFinish = { onBack() },
        onBack = onBack,
    )
}
