package io.github.sadami3066.sora.ui.workspaces

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.live2d.Live2DImportException
import io.github.sadami3066.sora.data.live2d.Live2DModelInfo
import io.github.sadami3066.sora.data.live2d.Live2DModelStore
import io.github.sadami3066.sora.data.live2d.Live2DVendorStatus
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIcon
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdListRow
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.ui.live2d.Live2DRendererView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * M4 Live2D 立绘页（计划书 1.11.2 M4 第 1、2、4 条）：
 * 渲染库 / 模型导入（私有目录，不入 Git）→ 挂载选择 → WebView 预览 → 口型档位。
 */
@Composable
fun Live2DModelScreen(
    workspace: RuntimeWorkspace,
    store: Live2DModelStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reloadKey by remember(workspace.id) { mutableStateOf(0) }
    var models by remember(workspace.id) { mutableStateOf<List<Live2DModelInfo>>(emptyList()) }
    var selectedId by remember(workspace.id) { mutableStateOf<String?>(null) }
    var selectedPath by remember(workspace.id) { mutableStateOf<String?>(null) }
    var vendor by remember(workspace.id) { mutableStateOf(Live2DVendorStatus(emptySet())) }
    var mouthMode by remember(workspace.id) { mutableStateOf(Live2DModelStore.MOUTH_MODE_RMS) }
    var busy by remember(workspace.id) { mutableStateOf(false) }
    var errorText by remember(workspace.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(workspace.id, reloadKey) {
        val loaded = withContext(Dispatchers.IO) {
            val current = store.selected(workspace.id)
            Live2DLoad(
                models = store.list(workspace.id),
                selected = current,
                selectedPath = current?.let { store.modelEntryRelativePath(workspace.id, it) },
                vendor = store.vendorStatus(),
                mouthMode = store.mouthMode(workspace.id),
            )
        }
        models = loaded.models
        selectedId = loaded.selected
        selectedPath = loaded.selectedPath
        vendor = loaded.vendor
        mouthMode = loaded.mouthMode
    }

    fun importZip(uri: Uri, block: suspend (ByteArray) -> Unit) {
        if (busy) return
        busy = true
        errorText = null
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = readZipBytes(context, uri)
                    block(bytes)
                }
            }
            busy = false
            result.onSuccess { reloadKey += 1 }.onFailure { error ->
                errorText = (error as? Live2DImportException)?.detail
                    ?: error.message
                    ?: error.javaClass.simpleName
            }
        }
    }

    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importZip(uri) { bytes ->
                val info = store.importModel(workspace.id, bytes)
                store.select(workspace.id, info.id)
            }
        }
    }
    val importVendor = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importZip(uri) { bytes -> store.importVendor(bytes) }
        }
    }

    DdPageScaffold(
        topBar = {
            DdIconButton(
                icon = DdIcons.ArrowLeft,
                onClick = onBack,
                contentDescription = stringResource(R.string.live2d_back),
                tint = colors.ink,
                iconSize = 21.dp,
            )
        },
        modifier = modifier.testTag("live2d_screen"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            DdSectionLabel(stringResource(R.string.live2d_title))
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .testTag("live2d_preview"),
            ) {
                if (vendor.ready && selectedPath != null) {
                    Live2DRendererView(
                        rootDir = store.baseDir(),
                        modelRelativePath = selectedPath,
                        vendorReady = true,
                        modifier = Modifier.fillMaxWidth().height(300.dp),
                        onError = { message -> errorText = message },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.live2d_preview_missing),
                        modifier = Modifier.padding(vertical = 24.dp),
                        style = DdType.bodySmall,
                        color = colors.inkTertiary,
                    )
                }
            }
            errorText?.let { message ->
                Text(
                    text = message,
                    modifier = Modifier.padding(top = 8.dp),
                    style = DdType.bodySmall,
                    color = colors.danger,
                )
            }
            Spacer(Modifier.height(20.dp))
            DdSectionLabel(stringResource(R.string.live2d_vendor_section))
            Spacer(Modifier.height(8.dp))
            DdGroupCard {
                DdListRow(
                    icon = DdIcons.Package,
                    title = stringResource(R.string.live2d_vendor_title),
                    value = if (vendor.ready) {
                        stringResource(R.string.live2d_vendor_ready)
                    } else {
                        stringResource(R.string.live2d_vendor_missing, vendor.missing.joinToString(" / "))
                    },
                    onClick = { importVendor.launch(arrayOf(*ZIP_MIME_TYPES)) },
                    enabled = !busy,
                    showChevron = true,
                    modifier = Modifier.testTag("live2d_vendor_import"),
                )
                DdRowDivider(leadingInset = 50.dp)
                Text(
                    text = stringResource(R.string.live2d_vendor_hint),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(20.dp))
            DdSectionLabel(stringResource(R.string.live2d_model_section))
            Spacer(Modifier.height(8.dp))
            DdGroupCard {
                DdListRow(
                    icon = DdIcons.Download,
                    title = stringResource(R.string.live2d_model_import),
                    onClick = { importModel.launch(arrayOf(*ZIP_MIME_TYPES)) },
                    enabled = !busy,
                    showChevron = true,
                    modifier = Modifier.testTag("live2d_model_import"),
                )
                if (models.isEmpty()) {
                    DdRowDivider(leadingInset = 50.dp)
                    DdListRow(
                        title = stringResource(R.string.live2d_model_empty),
                        onClick = null,
                        enabled = false,
                    )
                } else {
                    models.forEach { model ->
                        DdRowDivider(leadingInset = 50.dp)
                        DdListRow(
                            icon = DdIcons.Image,
                            title = model.name,
                            subtitle = if (model.id == selectedId) {
                                stringResource(R.string.live2d_model_mounted)
                            } else {
                                stringResource(R.string.live2d_model_not_mounted)
                            },
                            onClick = {
                                scope.launch {
                                    store.select(workspace.id, model.id)
                                    reloadKey += 1
                                }
                            },
                            trailing = {
                                if (model.id == selectedId) {
                                    DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp)
                                }
                                DdIconButton(
                                    icon = DdIcons.Trash,
                                    onClick = {
                                        scope.launch {
                                            store.deleteModel(workspace.id, model.id)
                                            reloadKey += 1
                                        }
                                    },
                                    contentDescription = stringResource(R.string.live2d_model_delete),
                                    tint = colors.inkTertiary,
                                    iconSize = 18.dp,
                                )
                            },
                            modifier = Modifier.testTag("live2d_model_${model.id}"),
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            DdSectionLabel(stringResource(R.string.live2d_mouth_section))
            Spacer(Modifier.height(8.dp))
            DdGroupCard {
                DdListRow(
                    title = stringResource(R.string.live2d_mouth_rms),
                    onClick = {
                        scope.launch {
                            store.setMouthMode(workspace.id, Live2DModelStore.MOUTH_MODE_RMS)
                            mouthMode = Live2DModelStore.MOUTH_MODE_RMS
                        }
                    },
                    trailing = {
                        if (mouthMode == Live2DModelStore.MOUTH_MODE_RMS) {
                            DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp)
                        }
                    },
                )
                DdRowDivider(leadingInset = 16.dp)
                DdListRow(
                    title = stringResource(R.string.live2d_mouth_vowel),
                    onClick = {
                        scope.launch {
                            store.setMouthMode(workspace.id, Live2DModelStore.MOUTH_MODE_VOWEL)
                            mouthMode = Live2DModelStore.MOUTH_MODE_VOWEL
                        }
                    },
                    trailing = {
                        if (mouthMode == Live2DModelStore.MOUTH_MODE_VOWEL) {
                            DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp)
                        }
                    },
                )
                DdRowDivider(leadingInset = 16.dp)
                Text(
                    text = stringResource(R.string.live2d_mouth_hint),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                )
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

private data class Live2DLoad(
    val models: List<Live2DModelInfo>,
    val selected: String?,
    val selectedPath: String?,
    val vendor: Live2DVendorStatus,
    val mouthMode: String,
)

private fun readZipBytes(context: Context, uri: Uri): ByteArray {
    val stream = context.contentResolver.openInputStream(uri)
        ?: throw Live2DImportException("file_unreadable", "无法打开所选文件")
    return stream.use { it.readBytes() }
}

private val ZIP_MIME_TYPES = arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")
