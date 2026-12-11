package io.github.sadami3066.sora.ui.localmodel

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.log.Telemetry
import io.github.sadami3066.sora.design.DdChip
import io.github.sadami3066.sora.design.DdDialog
import io.github.sadami3066.sora.design.DdEmptyState
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdSearchField
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdSheet
import io.github.sadami3066.sora.design.DdSheetHeader
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdSpinner
import io.github.sadami3066.sora.design.DdTextAction
import io.github.sadami3066.sora.design.DdTextField
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.localmodel.DeviceProfile
import io.github.sadami3066.sora.localmodel.GenerationChunk
import io.github.sadami3066.sora.localmodel.GenerationParams
import io.github.sadami3066.sora.localmodel.GgufRemoteSearch
import io.github.sadami3066.sora.localmodel.LlamaEngineLite
import io.github.sadami3066.sora.localmodel.LocalChatPrefs
import io.github.sadami3066.sora.localmodel.LocalChatMessage
import io.github.sadami3066.sora.localmodel.LocalModelManager
import io.github.sadami3066.sora.localmodel.ModelCatalog
import io.github.sadami3066.sora.localmodel.ModelDownloader
import io.github.sadami3066.sora.localmodel.ModelFit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ModelTab { RECOMMEND, HOT, NEW, FIT }

private sealed interface RemoteUi {
    data object Idle : RemoteUi
    data object Loading : RemoteUi
    data class Done(val result: GgufRemoteSearch.SearchResult) : RemoteUi
    data class Failed(val message: String) : RemoteUi
}

/**
 * 本地模型管理页：远程实时检索、推荐 / 热门 / 最新 / 适合本机、下载 / 激活 / 删除，
 * 以及本地服务开关、接口地址与试运行。
 *
 * [embedded] = true 时作为「模型设置 → 本地模型」tab 的内容渲染，不再画自己的返回栏。
 */
@Composable
fun LocalModelScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    onModelActivated: (ModelCatalog.Spec) -> Unit = {},
) {
    if (embedded) {
        LocalModelBody(Modifier.fillMaxSize(), onModelActivated)
    } else {
        val colors = soraColors()
        DdPageScaffold(
            topBar = {
                DdIconButton(
                    icon = DdIcons.ArrowLeft,
                    onClick = onBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = colors.ink,
                    iconSize = 21.dp,
                )
            },
            modifier = modifier,
        ) {
            LocalModelBody(Modifier.fillMaxSize(), onModelActivated)
        }
    }
}

@Composable
private fun LocalModelBody(modifier: Modifier = Modifier, onModelActivated: (ModelCatalog.Spec) -> Unit = {}) {
    val colors = soraColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LocalModelManager.requireInitialized()

    val installed by LocalModelManager.store.installedIds.collectAsStateWithLifecycle()
    val activeId by LocalModelManager.store.activeModelId.collectAsStateWithLifecycle()
    val progress by LocalModelManager.downloader.progress.collectAsStateWithLifecycle()
    val serverRunning by LocalModelManager.serverRunning.collectAsStateWithLifecycle()
    val serverPort by LocalModelManager.serverPort.collectAsStateWithLifecycle()
    val engineState by LocalModelManager.engine.state.collectAsStateWithLifecycle()
    val lastError by LocalModelManager.lastError.collectAsStateWithLifecycle()

    val remote = remember { GgufRemoteSearch() }
    val device = remember(context) { DeviceProfile.read(context) }
    var tab by rememberSaveable { mutableStateOf(ModelTab.RECOMMEND) }
    var query by rememberSaveable { mutableStateOf("") }
    var remoteUi by remember { mutableStateOf<RemoteUi>(RemoteUi.Idle) }
    var detailHit by remember { mutableStateOf<GgufRemoteSearch.Hit?>(null) }

    var pendingDelete by remember { mutableStateOf<ModelCatalog.Spec?>(null) }
    var portText by remember { mutableStateOf(serverPort.toString()) }
    var portInvalid by remember { mutableStateOf(false) }
    LaunchedEffect(serverPort) { portText = serverPort.toString() }

    var prompt by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        Telemetry.track(Telemetry.Event.MODEL_MANAGER_OPEN)
    }

    // 搜索框实时检索：停手 450ms 再请求，避免逐字打满远程接口。
    LaunchedEffect(query) {
        val keyword = query.trim()
        if (keyword.isBlank()) {
            remoteUi = RemoteUi.Idle
            return@LaunchedEffect
        }
        delay(450)
        remoteUi = RemoteUi.Loading
        remoteUi = runCatching { remote.search(keyword) }.fold(
            onSuccess = { RemoteUi.Done(it) },
            onFailure = { RemoteUi.Failed(it.message ?: "网络错误") },
        )
    }

    val allModels = ModelCatalog.all()
    val installedModels = allModels.filter { it.id in installed }
    val downloading = progress.values.filter {
        it.phase == ModelDownloader.Phase.RUNNING ||
            it.phase == ModelDownloader.Phase.VERIFYING ||
            it.phase == ModelDownloader.Phase.FAILED
    }
    val browseModels = when (tab) {
        ModelTab.RECOMMEND -> ModelFit.recommend(allModels, device)
        ModelTab.HOT -> ModelFit.popular(allModels)
        ModelTab.NEW -> ModelFit.newest(allModels)
        ModelTab.FIT -> ModelFit.suitable(allModels, device)
    }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DdSpacing.ScreenHorizontal)
            .navigationBarsPadding()
            .padding(bottom = DdSpacing.Xl),
    ) {
        Text(stringResource(R.string.local_model_title), style = DdType.pageTitle, color = colors.ink)
        Spacer(Modifier.height(DdSpacing.Xs))
        Text(
            stringResource(R.string.local_model_intro),
            style = DdType.bodySmall,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(DdSpacing.Xxs))
        Text(
            stringResource(
                R.string.local_model_device_summary,
                ModelFit.formatSize(device.totalRamBytes),
                ModelFit.formatSize(device.availableStorageBytes),
            ),
            style = DdType.micro,
            color = colors.inkTertiary,
        )
        if (!device.supportsLocalEngine) {
            Spacer(Modifier.height(DdSpacing.Xxs))
            Text(
                stringResource(R.string.local_model_device_unsupported),
                style = DdType.micro,
                color = colors.danger,
            )
        }
        if (lastError != null) {
            Spacer(Modifier.height(DdSpacing.Sm))
            Text(
                stringResource(R.string.local_model_failed, lastError.orEmpty()),
                style = DdType.bodySmall,
                color = colors.danger,
            )
        }

        Spacer(Modifier.height(DdSpacing.Lg))
        DdSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.local_model_search_hint),
            clearContentDescription = stringResource(R.string.search_clear),
            fieldTestTag = "local_model_search",
        )
        Spacer(Modifier.height(DdSpacing.Sm))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(DdSpacing.Xs),
        ) {
            ModelTab.entries.forEach { item ->
                DdChip(
                    text = stringResource(item.labelRes()),
                    selected = tab == item,
                    onClick = { tab = item },
                )
            }
        }

        if (query.isNotBlank()) {
            Spacer(Modifier.height(DdSpacing.Lg))
            DdSectionLabel(stringResource(R.string.local_model_search_results))
            when (val ui = remoteUi) {
                RemoteUi.Idle, RemoteUi.Loading -> Row(
                    Modifier.fillMaxWidth().padding(vertical = DdSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DdSpinner()
                    Spacer(Modifier.width(DdSpacing.Sm))
                    Text(
                        stringResource(R.string.local_model_searching),
                        style = DdType.bodySmall,
                        color = colors.inkTertiary,
                    )
                }

                is RemoteUi.Failed -> Text(
                    stringResource(R.string.local_model_search_failed, ui.message),
                    style = DdType.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(vertical = DdSpacing.Sm),
                )

                is RemoteUi.Done -> {
                    ui.result.errors.forEach { error ->
                        Text(
                            error,
                            style = DdType.micro,
                            color = colors.inkTertiary,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                    if (ui.result.hits.isEmpty()) {
                        DdEmptyState(stringResource(R.string.local_model_search_empty))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(DdSpacing.Sm)) {
                            ui.result.hits.forEach { hit ->
                                RemoteHitCard(
                                    hit = hit,
                                    device = device,
                                    onOpen = { detailHit = hit },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (downloading.isNotEmpty()) {
                Spacer(Modifier.height(DdSpacing.Lg))
                DdSectionLabel(stringResource(R.string.local_model_section_downloads))
                Column(verticalArrangement = Arrangement.spacedBy(DdSpacing.Sm)) {
                    downloading.forEach { item ->
                        DownloadingCard(
                            progress = item,
                            spec = allModels.firstOrNull { it.id == item.modelId },
                            onCancel = { LocalModelManager.downloader.cancel(item.modelId) },
                        )
                    }
                }
            }

            if (installedModels.isNotEmpty()) {
                Spacer(Modifier.height(DdSpacing.Lg))
                DdSectionLabel(
                    "${stringResource(R.string.local_model_section_installed)} · " +
                        stringResource(R.string.local_model_installed_count, installedModels.size),
                )
                Column(verticalArrangement = Arrangement.spacedBy(DdSpacing.Sm)) {
                    installedModels.forEach { spec ->
                        InstalledCard(
                            spec = spec,
                            active = spec.id == activeId,
                            onActivate = {
                                LocalModelManager.store.setActive(spec.id)
                                LocalModelManager.startService(context)
                                onModelActivated(spec)
                            },
                            onDelete = { pendingDelete = spec },
                        )
                    }
                }
            }

            Spacer(Modifier.height(DdSpacing.Lg))
            DdSectionLabel(stringResource(R.string.local_model_section_browse))
            if (browseModels.isEmpty()) {
                DdEmptyState(stringResource(R.string.local_model_empty_tab))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(DdSpacing.Sm)) {
                    browseModels.forEach { spec ->
                        ModelCard(
                            spec = spec,
                            device = device,
                            installed = spec.id in installed,
                            active = spec.id == activeId,
                            progress = progress[spec.id],
                            onDownload = { LocalModelManager.downloader.start(spec) },
                            onCancel = {
                                LocalModelManager.downloader.cancel(spec.id)
                                Telemetry.track(
                                    Telemetry.Event.MODEL_DOWNLOAD_CANCEL,
                                    mapOf("模型" to spec.displayName),
                                )
                            },
                            onActivate = {
                                LocalModelManager.store.setActive(spec.id)
                                LocalModelManager.startService(context)
                                onModelActivated(spec)
                            },
                            onDelete = { pendingDelete = spec },
                        )
                    }
                }
            }
            Spacer(Modifier.height(DdSpacing.Xxs))
            Text(
                stringResource(R.string.local_model_download_hint),
                style = DdType.micro,
                color = colors.inkTertiary,
            )
        }

        Spacer(Modifier.height(DdSpacing.Lg))
        DdSectionLabel(stringResource(R.string.local_model_section_service))
        DdGroupCard {
            Column(Modifier.padding(DdSpacing.Md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (serverRunning) {
                                stringResource(R.string.local_model_service_running, serverPort)
                            } else {
                                stringResource(R.string.local_model_service_stopped)
                            },
                            style = DdType.body,
                            color = colors.ink,
                        )
                        Text(
                            engineStateLabel(engineState),
                            style = DdType.micro,
                            color = colors.inkTertiary,
                        )
                    }
                    DdTextAction(
                        text = stringResource(
                            if (serverRunning) R.string.local_model_stop else R.string.local_model_start,
                        ),
                        onClick = {
                            if (serverRunning) {
                                LocalModelManager.stopService(context)
                            } else {
                                LocalModelManager.startService(context)
                                // 已有激活模型时等价于一次激活：补写默认对话配置
                                LocalModelManager.store.activeModelId.value
                                    ?.let { id -> ModelCatalog.find(id) }
                                    ?.let(onModelActivated)
                            }
                        },
                    )
                }
                Spacer(Modifier.height(DdSpacing.Sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DdTextField(
                        value = portText,
                        onValueChange = { value ->
                            portText = value.filter(Char::isDigit).take(5)
                            val parsed = portText.toIntOrNull()
                            portInvalid = parsed == null || parsed !in 1024..65535
                        },
                        placeholder = stringResource(R.string.local_model_port),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        testTag = "local_model_port",
                    )
                    Spacer(Modifier.width(DdSpacing.Sm))
                    DdTextAction(
                        text = stringResource(R.string.local_model_port),
                        onClick = {
                            val parsed = portText.toIntOrNull()
                            if (parsed != null && LocalModelManager.setPort(parsed)) {
                                portInvalid = false
                            } else {
                                portInvalid = true
                            }
                        },
                        enabled = !serverRunning,
                    )
                }
                if (portInvalid) {
                    Text(
                        stringResource(R.string.local_model_port_invalid),
                        style = DdType.micro,
                        color = colors.danger,
                    )
                }
                Spacer(Modifier.height(DdSpacing.Sm))
                val baseUrl = "http://127.0.0.1:$serverPort/v1"
                Text(stringResource(R.string.local_model_base_url), style = DdType.micro, color = colors.inkTertiary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        baseUrl,
                        style = DdType.numeric,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    DdTextAction(
                        text = stringResource(R.string.local_model_copy),
                        onClick = {
                            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(
                                android.content.ClipData.newPlainText("base_url", baseUrl),
                            )
                            Toast.makeText(context, R.string.local_model_copied, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(DdSpacing.Lg))
        DdSectionLabel(stringResource(R.string.local_model_section_test))
        DdGroupCard {
            Column(Modifier.padding(DdSpacing.Md)) {
                DdTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = stringResource(R.string.local_model_test_hint),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    testTag = "local_model_prompt",
                )
                Spacer(Modifier.height(DdSpacing.Sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            testing -> stringResource(R.string.local_model_test_running)
                            engineState is LlamaEngineLite.State.Ready -> engineStateLabel(engineState)
                            else -> stringResource(R.string.local_model_no_active)
                        },
                        style = DdType.micro,
                        color = colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    DdTextAction(
                        text = stringResource(R.string.local_model_test_run),
                        onClick = {
                            if (prompt.isBlank()) {
                                Toast.makeText(context, R.string.local_model_test_empty, Toast.LENGTH_SHORT).show()
                                return@DdTextAction
                            }
                            testing = true
                            output = ""
                            scope.launch {
                                runCatching {
                                    LocalModelManager.engine.generate(
                                        listOf(LocalChatMessage(LocalChatMessage.USER, prompt)),
                                        GenerationParams(
                                            maxTokens = 256,
                                            thinking = LocalChatPrefs.thinking.value,
                                        ),
                                    ).collect { chunk ->
                                        when (chunk) {
                                            is GenerationChunk.Token -> output += chunk.text
                                            else -> Unit
                                        }
                                    }
                                }.onFailure { output = it.message ?: "error" }
                                testing = false
                            }
                        },
                        enabled = !testing && engineState is LlamaEngineLite.State.Ready,
                    )
                }
                if (output.isNotEmpty()) {
                    Spacer(Modifier.height(DdSpacing.Sm))
                    Text(
                        output,
                        style = DdType.bodySmall,
                        color = colors.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.wash, RoundedCornerShape(10.dp))
                            .padding(DdSpacing.Sm),
                    )
                }
            }
        }
    }

    detailHit?.let { hit ->
        RemoteRepoSheet(
            hit = hit,
            remote = remote,
            device = device,
            onDismiss = { detailHit = null },
            onDownload = { spec ->
                LocalModelManager.store.register(spec)
                LocalModelManager.downloader.start(spec)
                detailHit = null
            },
        )
    }

    pendingDelete?.let { spec ->
        DdDialog(
            onDismissRequest = { pendingDelete = null },
            title = stringResource(R.string.local_model_delete_confirm),
            content = {
                Text(
                    stringResource(R.string.local_model_delete_confirm_desc),
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
            },
            actions = {
                DdTextAction(
                    text = stringResource(R.string.local_model_cancel),
                    onClick = { pendingDelete = null },
                    color = colors.inkSecondary,
                )
                DdTextAction(
                    text = stringResource(R.string.local_model_delete),
                    onClick = {
                        pendingDelete = null
                        scope.launch {
                            LocalModelManager.onModelDeleted(spec.id)
                            LocalModelManager.store.delete(spec)
                            Telemetry.track(
                                Telemetry.Event.MODEL_DELETE,
                                mapOf("模型" to spec.displayName),
                            )
                        }
                    },
                    color = colors.danger,
                )
            },
        )
    }
}

@Composable
private fun RemoteHitCard(
    hit: GgufRemoteSearch.Hit,
    device: ModelFit.Device,
    onOpen: () -> Unit,
) {
    val colors = soraColors()
    val estimated = hit.estimatedBytes
    DdGroupCard {
        Column(Modifier.padding(DdSpacing.Md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        hit.id,
                        style = DdType.heading,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            R.string.local_model_remote_stats,
                            if (hit.site == GgufRemoteSearch.Site.HF) "HuggingFace" else "ModelScope",
                            formatDownloads(hit.downloads),
                            hit.updated.ifBlank { "—" },
                        ),
                        style = DdType.micro,
                        color = colors.inkTertiary,
                    )
                }
                DdTextAction(
                    text = stringResource(R.string.local_model_view_files),
                    onClick = onOpen,
                )
            }
            Spacer(Modifier.height(DdSpacing.Xxs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        R.string.local_model_remote_size,
                        ModelFit.formatSize(estimated),
                        "GGUF",
                    ),
                    style = DdType.micro,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (hit.gated) {
                    Text(
                        stringResource(R.string.local_model_gated),
                        style = DdType.micro,
                        color = colors.warning,
                    )
                } else if (estimated > 0L) {
                    MemoryBadge(ModelFit.memoryLevel(estimated, device.totalRamBytes))
                }
            }
        }
    }
}

@Composable
private fun RemoteRepoSheet(
    hit: GgufRemoteSearch.Hit,
    remote: GgufRemoteSearch,
    device: ModelFit.Device,
    onDismiss: () -> Unit,
    onDownload: (ModelCatalog.Spec) -> Unit,
) {
    val colors = soraColors()
    var options by remember(hit) { mutableStateOf<List<GgufRemoteSearch.FileOption>?>(null) }
    var error by remember(hit) { mutableStateOf<String?>(null) }
    LaunchedEffect(hit) {
        runCatching { remote.files(hit) }.fold(
            onSuccess = { options = it },
            onFailure = { error = it.message ?: "网络错误" },
        )
    }
    DdSheet(onDismiss = onDismiss) {
        DdSheetHeader(title = hit.id, onClose = onDismiss)
        when {
            error != null -> Text(
                stringResource(R.string.local_model_files_failed, error.orEmpty()),
                style = DdType.bodySmall,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = DdSpacing.Lg, vertical = DdSpacing.Sm),
            )

            options == null -> Row(
                Modifier.fillMaxWidth().padding(DdSpacing.Lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DdSpinner()
                Spacer(Modifier.width(DdSpacing.Sm))
                Text(
                    stringResource(R.string.local_model_files_loading),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            options.isNullOrEmpty() -> DdEmptyState(stringResource(R.string.local_model_files_empty))

            else -> Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DdSpacing.Lg)
                    .padding(bottom = DdSpacing.Xl),
            ) {
                Text(
                    stringResource(R.string.local_model_files_title),
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
                Spacer(Modifier.height(DdSpacing.Sm))
                options.orEmpty().forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = DdSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                option.name,
                                style = DdType.body,
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    buildString {
                                        append(ModelFit.formatSize(option.sizeBytes))
                                        option.quant?.let {
                                            append(" · ")
                                            append(it)
                                        }
                                        if (option.splitParts > 1) {
                                            append(" · ")
                                            append(option.splitParts)
                                            append(" 个分卷")
                                        }
                                    },
                                    style = DdType.micro,
                                    color = colors.inkTertiary,
                                    modifier = Modifier.weight(1f),
                                )
                                MemoryBadge(ModelFit.memoryLevel(option.sizeBytes, device.totalRamBytes))
                            }
                        }
                        Spacer(Modifier.width(DdSpacing.Sm))
                        DdTextAction(
                            text = stringResource(R.string.local_model_download),
                            onClick = { onDownload(remote.specFor(hit, option)) },
                            enabled = !hit.gated && device.supportsLocalEngine &&
                                ModelFit.storageLevel(option.sizeBytes, device.availableStorageBytes) !=
                                ModelFit.Level.SHORT,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadingCard(
    progress: ModelDownloader.Progress,
    spec: ModelCatalog.Spec?,
    onCancel: () -> Unit,
) {
    val colors = soraColors()
    DdGroupCard {
        Column(Modifier.padding(DdSpacing.Md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        spec?.displayName ?: progress.modelId,
                        style = DdType.heading,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when (progress.phase) {
                            ModelDownloader.Phase.VERIFYING -> stringResource(R.string.local_model_verifying)
                            ModelDownloader.Phase.FAILED -> stringResource(
                                R.string.local_model_failed,
                                progress.message.orEmpty(),
                            )

                            else -> buildString {
                                append("${progress.percent}%")
                                progress.sourceLabel?.let {
                                    append(" · ")
                                    append(stringResource(R.string.local_model_source, it))
                                }
                            }
                        },
                        style = DdType.micro,
                        color = if (progress.phase == ModelDownloader.Phase.FAILED) colors.danger else colors.inkTertiary,
                    )
                }
                DdTextAction(
                    text = stringResource(R.string.local_model_cancel),
                    onClick = onCancel,
                    color = colors.inkSecondary,
                )
            }
            if (progress.phase != ModelDownloader.Phase.FAILED) {
                Spacer(Modifier.height(DdSpacing.Sm))
                LinearProgressIndicator(
                    progress = {
                        if (progress.phase == ModelDownloader.Phase.VERIFYING) {
                            1f
                        } else {
                            progress.percent / 100f
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun InstalledCard(
    spec: ModelCatalog.Spec,
    active: Boolean,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = soraColors()
    DdGroupCard {
        Column(Modifier.padding(DdSpacing.Md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            spec.displayName,
                            style = DdType.heading,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (active) {
                            Spacer(Modifier.size(DdSpacing.Xxs))
                            Text(
                                stringResource(R.string.local_model_active_badge),
                                style = DdType.micro,
                                color = colors.accent,
                            )
                        }
                    }
                    Text(
                        "${spec.parameters} · ${spec.quant} · ${ModelFit.formatSize(spec.sizeBytes)}",
                        style = DdType.micro,
                        color = colors.inkTertiary,
                    )
                }
                if (!active) {
                    DdTextAction(
                        text = stringResource(R.string.local_model_activate),
                        onClick = onActivate,
                    )
                }
                DdTextAction(
                    text = stringResource(R.string.local_model_delete),
                    onClick = onDelete,
                    color = colors.danger,
                )
            }
        }
    }
}

@Composable
private fun ModelCard(
    spec: ModelCatalog.Spec,
    device: ModelFit.Device,
    installed: Boolean,
    active: Boolean,
    progress: ModelDownloader.Progress?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = soraColors()
    val phase = progress?.phase ?: ModelDownloader.Phase.IDLE
    DdGroupCard {
        Column(Modifier.padding(DdSpacing.Md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(spec.displayName, style = DdType.heading, color = colors.ink)
                        if (active) {
                            Spacer(Modifier.size(DdSpacing.Xxs))
                            Text(
                                stringResource(R.string.local_model_active_badge),
                                style = DdType.micro,
                                color = colors.accent,
                            )
                        }
                    }
                    Text(
                        "${spec.parameters} · ${spec.quant} · ${ModelFit.formatSize(spec.sizeBytes)}",
                        style = DdType.micro,
                        color = colors.inkTertiary,
                    )
                }
                when {
                    phase == ModelDownloader.Phase.RUNNING || phase == ModelDownloader.Phase.VERIFYING ->
                        DdTextAction(
                            text = stringResource(R.string.local_model_cancel),
                            onClick = onCancel,
                            color = colors.inkSecondary,
                        )

                    installed -> DdTextAction(
                        text = stringResource(R.string.local_model_delete),
                        onClick = onDelete,
                        color = colors.danger,
                    )

                    else -> DdTextAction(
                        text = stringResource(R.string.local_model_download),
                        onClick = onDownload,
                        enabled = device.supportsLocalEngine,
                    )
                }
            }
            Spacer(Modifier.height(DdSpacing.Xxs))
            Text(
                if (isEnglish()) spec.descriptionEn else spec.descriptionZh,
                style = DdType.bodySmall,
                color = colors.inkSecondary,
            )
            Spacer(Modifier.height(DdSpacing.Xxs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemoryBadge(ModelFit.memoryLevel(spec, device))
                if (ModelFit.storageLevel(spec, device) == ModelFit.Level.SHORT) {
                    Spacer(Modifier.width(DdSpacing.Xxs))
                    Text(
                        stringResource(R.string.local_model_storage_short),
                        style = DdType.micro,
                        color = colors.danger,
                    )
                }
            }
            when (phase) {
                ModelDownloader.Phase.RUNNING, ModelDownloader.Phase.VERIFYING -> {
                    Spacer(Modifier.height(DdSpacing.Sm))
                    LinearProgressIndicator(
                        progress = {
                            if (phase == ModelDownloader.Phase.VERIFYING) {
                                1f
                            } else {
                                progress?.percent?.div(100f) ?: 0f
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        buildString {
                            append(
                                if (phase == ModelDownloader.Phase.VERIFYING) {
                                    stringResource(R.string.local_model_verifying)
                                } else {
                                    "${progress?.percent ?: 0}%"
                                },
                            )
                            progress?.sourceLabel?.let {
                                append(" · ")
                                append(stringResource(R.string.local_model_source, it))
                            }
                        },
                        style = DdType.micro,
                        color = colors.inkTertiary,
                    )
                }

                ModelDownloader.Phase.FAILED -> {
                    Text(
                        stringResource(R.string.local_model_failed, progress?.message.orEmpty()),
                        style = DdType.micro,
                        color = colors.danger,
                    )
                }

                ModelDownloader.Phase.DONE -> Unit
                else -> Unit
            }
            if (installed && !active) {
                Spacer(Modifier.height(DdSpacing.Xxs))
                DdTextAction(
                    text = stringResource(R.string.local_model_activate),
                    onClick = onActivate,
                )
            }
        }
    }
}

@Composable
private fun MemoryBadge(level: ModelFit.Level) {
    val colors = soraColors()
    val text = when (level) {
        ModelFit.Level.ENOUGH -> R.string.local_model_mem_enough
        ModelFit.Level.TIGHT -> R.string.local_model_mem_tight
        ModelFit.Level.SHORT -> R.string.local_model_mem_short
    }
    val color = when (level) {
        ModelFit.Level.ENOUGH -> colors.success
        ModelFit.Level.TIGHT -> colors.warning
        ModelFit.Level.SHORT -> colors.danger
    }
    Text(
        stringResource(text),
        style = DdType.micro,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun engineStateLabel(state: LlamaEngineLite.State): String = when (state) {
    LlamaEngineLite.State.Unloaded -> stringResource(R.string.local_model_service_stopped)
    LlamaEngineLite.State.Loading -> stringResource(R.string.local_model_service_loading)
    is LlamaEngineLite.State.Ready -> state.backend
    is LlamaEngineLite.State.Failed -> state.message
}

private fun ModelTab.labelRes(): Int = when (this) {
    ModelTab.RECOMMEND -> R.string.local_model_tab_recommend
    ModelTab.HOT -> R.string.local_model_tab_hot
    ModelTab.NEW -> R.string.local_model_tab_new
    ModelTab.FIT -> R.string.local_model_tab_fit
}

private fun formatDownloads(value: Long): String = when {
    value >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 1_000L -> "${value / 1_000L}K"
    else -> value.toString()
}

private fun isEnglish(): Boolean =
    java.util.Locale.getDefault().language.startsWith("en")
