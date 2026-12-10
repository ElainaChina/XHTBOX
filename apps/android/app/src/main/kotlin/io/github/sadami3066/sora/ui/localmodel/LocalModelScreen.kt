package io.github.sadami3066.sora.ui.localmodel

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.log.Telemetry
import io.github.sadami3066.sora.design.DdDialog
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdTextAction
import io.github.sadami3066.sora.design.DdTextField
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.localmodel.GenerationChunk
import io.github.sadami3066.sora.localmodel.GenerationParams
import io.github.sadami3066.sora.localmodel.LlamaEngineLite
import io.github.sadami3066.sora.localmodel.LocalChatMessage
import io.github.sadami3066.sora.localmodel.LocalModelManager
import io.github.sadami3066.sora.localmodel.ModelCatalog
import io.github.sadami3066.sora.localmodel.ModelDownloader
import kotlinx.coroutines.launch

/** 本地模型管理页：下载/激活/删除、服务开关、接口地址与试运行。 */
@Composable
fun LocalModelScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        Column(
            Modifier
                .fillMaxSize()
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
            if (lastError != null) {
                Spacer(Modifier.height(DdSpacing.Sm))
                Text(
                    stringResource(R.string.local_model_failed, lastError.orEmpty()),
                    style = DdType.bodySmall,
                    color = colors.danger,
                )
            }

            Spacer(Modifier.height(DdSpacing.Lg))
            DdSectionLabel(stringResource(R.string.local_model_section_models))
            Column(verticalArrangement = Arrangement.spacedBy(DdSpacing.Sm)) {
                ModelCatalog.models.forEach { spec ->
                    ModelCard(
                        spec = spec,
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
                            if (serverRunning) {
                                LocalModelManager.startService(context)
                            }
                        },
                        onDelete = { pendingDelete = spec },
                    )
                }
            }
            Spacer(Modifier.height(DdSpacing.Xxs))
            Text(
                stringResource(R.string.local_model_download_hint),
                style = DdType.micro,
                color = colors.inkTertiary,
            )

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
                                            GenerationParams(maxTokens = 256),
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
private fun ModelCard(
    spec: ModelCatalog.Spec,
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
                        "${spec.family} · ${spec.parameters} · ${spec.quant} · ${spec.sizeBytes / 1024 / 1024} MB",
                        style = DdType.micro,
                        color = colors.inkTertiary,
                    )
                }
                when {
                    phase == ModelDownloader.Phase.RUNNING -> DdTextAction(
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
                    )
                }
            }
            Spacer(Modifier.height(DdSpacing.Xxs))
            Text(
                if (isEnglish()) spec.descriptionEn else spec.descriptionZh,
                style = DdType.bodySmall,
                color = colors.inkSecondary,
            )
            when (phase) {
                ModelDownloader.Phase.RUNNING, ModelDownloader.Phase.VERIFYING -> {
                    Spacer(Modifier.height(DdSpacing.Sm))
                    LinearProgressIndicator(
                        progress = { if (phase == ModelDownloader.Phase.VERIFYING) 1f else progress?.percent?.div(100f) ?: 0f },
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
private fun engineStateLabel(state: LlamaEngineLite.State): String = when (state) {
    LlamaEngineLite.State.Unloaded -> stringResource(R.string.local_model_service_stopped)
    LlamaEngineLite.State.Loading -> stringResource(R.string.local_model_service_loading)
    is LlamaEngineLite.State.Ready -> state.backend
    is LlamaEngineLite.State.Failed -> state.message
}

private fun isEnglish(): Boolean =
    java.util.Locale.getDefault().language.startsWith("en")
