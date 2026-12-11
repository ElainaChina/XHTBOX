package io.github.sadami3066.sora.ui.workspaces

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.persona.PersonaImportOutcome
import io.github.sadami3066.sora.data.persona.PersonaImportSelections
import io.github.sadami3066.sora.data.persona.PersonaImportTarget
import io.github.sadami3066.sora.data.persona.PersonaPackImportException
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdListRow
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdPrimaryButton
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdSwitch
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.persona.PersonaImportLine
import io.github.sadami3066.sora.runtime.persona.PersonaPack
import kotlinx.coroutines.launch

/**
 * M2 人格包导入向导（计划书 1.11.2 M2 第 2、4 条）：
 * 选择文件 → 校验并展示包内容 → 目标与字段级确认 → 导入 → 报告页（成功 / 跳过 / 降级）。
 * 校验在 [onPreview] 内完成，未通过时不进入确认步骤，任何字段都不落库。
 */
@Composable
fun PersonaImportScreen(
    workspace: RuntimeWorkspace,
    onPreview: suspend (Uri) -> PersonaPack,
    onApply: suspend (PersonaPack, PersonaImportTarget, PersonaImportSelections) -> PersonaImportOutcome,
    onFinish: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    val scope = rememberCoroutineScope()
    var pack by remember { mutableStateOf<PersonaPack?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<PersonaImportOutcome?>(null) }
    var createNewBot by rememberSaveable { mutableStateOf(false) }
    var newBotName by rememberSaveable { mutableStateOf("") }
    var selections by remember {
        mutableStateOf(
            PersonaImportSelections(
                applyName = false,
                applyPersonality = false,
            ),
        )
    }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        errorText = null
        scope.launch {
            runCatching { onPreview(uri) }
                .onSuccess { previewed ->
                    pack = previewed
                    newBotName = previewed.persona.name
                    selections = selections.copy(
                        applyName = true,
                        applyPersonality = previewed.persona.personality != null,
                        applyDefaultModel = previewed.config?.defaultModel != null,
                        applyCapabilities = previewed.skills.isNotEmpty() ||
                            previewed.config?.capabilities != null,
                    )
                }
                .onFailure { error ->
                    errorText = (error as? PersonaPackImportException)?.detail
                        ?: error.message
                        ?: error.javaClass.simpleName
                }
            busy = false
        }
    }

    DdPageScaffold(
        topBar = {
            DdIconButton(
                icon = DdIcons.ArrowLeft,
                onClick = onBack,
                contentDescription = stringResource(R.string.persona_import_back),
                tint = colors.ink,
                iconSize = 21.dp,
            )
        },
        modifier = modifier.testTag("persona_import"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            DdSectionLabel(stringResource(R.string.persona_import_title))
            Spacer(Modifier.height(12.dp))

            val current = pack
            val result = outcome
            when {
                result != null -> ReportSection(outcome = result, onDone = onFinish)

                current == null -> {
                    Text(
                        text = stringResource(R.string.persona_import_pick_summary),
                        style = DdType.bodySmall,
                        color = colors.inkTertiary,
                    )
                    Spacer(Modifier.height(16.dp))
                    DdPrimaryButton(
                        text = stringResource(
                            if (busy) R.string.persona_import_validating else R.string.persona_import_pick_action,
                        ),
                        enabled = !busy,
                        onClick = { pickFile.launch(PERSONA_PACK_MIME_TYPES) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    errorText?.let { message ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.persona_import_rejected) + "：" + message,
                            style = DdType.bodySmall,
                            color = colors.danger,
                        )
                    }
                }

                else -> {
                    PackSummary(pack = current)
                    Spacer(Modifier.height(20.dp))

                    DdSectionLabel(stringResource(R.string.persona_import_target_section))
                    Spacer(Modifier.height(8.dp))
                    DdGroupCard {
                        SelectionRow(
                            title = stringResource(R.string.persona_import_target_existing, workspace.name),
                            checked = !createNewBot,
                            tag = "persona_import_target_existing",
                            onCheckedChange = { createNewBot = false },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_target_new),
                            checked = createNewBot,
                            tag = "persona_import_target_new",
                            onCheckedChange = { createNewBot = true },
                        )
                    }
                    if (createNewBot) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.persona_import_new_name,
                                newBotName.ifBlank { current.persona.name },
                            ),
                            style = DdType.bodySmall,
                            color = colors.inkTertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    DdSectionLabel(stringResource(R.string.persona_import_fields_section))
                    Spacer(Modifier.height(8.dp))
                    DdGroupCard {
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_name),
                            checked = selections.applyName,
                            tag = "persona_import_field_name",
                            onCheckedChange = { selections = selections.copy(applyName = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_personality),
                            checked = selections.applyPersonality,
                            tag = "persona_import_field_personality",
                            onCheckedChange = { selections = selections.copy(applyPersonality = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_model),
                            subtitle = current.config?.defaultModel?.let { "${it.providerId}/${it.modelId}" },
                            checked = selections.applyDefaultModel,
                            tag = "persona_import_field_model",
                            onCheckedChange = { selections = selections.copy(applyDefaultModel = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_capabilities),
                            checked = selections.applyCapabilities,
                            tag = "persona_import_field_capabilities",
                            onCheckedChange = { selections = selections.copy(applyCapabilities = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_memories),
                            subtitle = stringResource(
                                R.string.persona_import_summary_counts,
                                current.fragments.size,
                                current.relationship?.relations?.size ?: 0,
                                current.skills.size,
                            ),
                            checked = selections.importMemories,
                            tag = "persona_import_field_memories",
                            onCheckedChange = { selections = selections.copy(importMemories = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_relations),
                            checked = selections.importRelations,
                            tag = "persona_import_field_relations",
                            onCheckedChange = { selections = selections.copy(importRelations = it) },
                        )
                        DdRowDivider(leadingInset = 0.dp)
                        SelectionRow(
                            title = stringResource(R.string.persona_import_field_growth),
                            checked = selections.importGrowth,
                            tag = "persona_import_field_growth",
                            onCheckedChange = { selections = selections.copy(importGrowth = it) },
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.persona_import_snapshot_note),
                        style = DdType.bodySmall,
                        color = colors.inkTertiary,
                    )
                    errorText?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.persona_import_failed, message),
                            style = DdType.bodySmall,
                            color = colors.danger,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    DdPrimaryButton(
                        text = stringResource(
                            if (busy) R.string.persona_import_running else R.string.persona_import_start,
                        ),
                        enabled = !busy && (!createNewBot || newBotName.isNotBlank()),
                        onClick = {
                            busy = true
                            errorText = null
                            scope.launch {
                                runCatching {
                                    onApply(
                                        current,
                                        if (createNewBot) {
                                            PersonaImportTarget.NewBot(newBotName)
                                        } else {
                                            PersonaImportTarget.ExistingBot(workspace)
                                        },
                                        selections,
                                    )
                                }.onSuccess { imported -> outcome = imported }
                                    .onFailure { error ->
                                        errorText = (error as? PersonaPackImportException)?.detail
                                            ?: error.message
                                            ?: error.javaClass.simpleName
                                    }
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun PackSummary(pack: PersonaPack) {
    val colors = soraColors()
    DdGroupCard {
        DdListRow(
            icon = DdIcons.Package,
            title = stringResource(R.string.persona_import_summary_persona, pack.persona.name),
            subtitle = pack.persona.personality?.take(60),
        )
        DdRowDivider(leadingInset = 50.dp)
        DdListRow(
            title = stringResource(R.string.persona_import_summary_section),
            value = stringResource(
                R.string.persona_import_summary_counts,
                pack.fragments.size,
                pack.relationship?.relations?.size ?: 0,
                pack.skills.size,
            ),
        )
    }
    if (pack.persona.boundaries.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = pack.persona.boundaries.joinToString("；").take(120),
            style = DdType.bodySmall,
            color = colors.inkTertiary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ReportSection(
    outcome: PersonaImportOutcome,
    onDone: () -> Unit,
) {
    val colors = soraColors()
    Text(
        text = outcome.workspaceName,
        style = DdType.pageTitle,
        color = colors.ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(16.dp))
    ReportGroup(
        label = stringResource(R.string.persona_import_report_imported),
        lines = outcome.report.imported,
    )
    Spacer(Modifier.height(12.dp))
    ReportGroup(
        label = stringResource(R.string.persona_import_report_skipped),
        lines = outcome.report.skipped,
    )
    Spacer(Modifier.height(12.dp))
    ReportGroup(
        label = stringResource(R.string.persona_import_report_degraded),
        lines = outcome.report.degraded,
    )
    if (outcome.notes.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        ReportGroup(
            label = stringResource(R.string.persona_import_notes),
            lines = outcome.notes.map { PersonaImportLine(it, "") },
        )
    }
    Spacer(Modifier.height(24.dp))
    DdPrimaryButton(
        text = stringResource(R.string.persona_import_done),
        onClick = onDone,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReportGroup(
    label: String,
    lines: List<PersonaImportLine>,
) {
    val colors = soraColors()
    DdSectionLabel(label)
    Spacer(Modifier.height(6.dp))
    if (lines.isEmpty()) {
        Text(
            text = stringResource(R.string.persona_import_report_empty),
            style = DdType.bodySmall,
            color = colors.inkTertiary,
        )
        return
    }
    DdGroupCard {
        lines.forEachIndexed { index, line ->
            if (index > 0) DdRowDivider(leadingInset = 0.dp)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    text = line.detail.ifEmpty { line.code },
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

@Composable
private fun SelectionRow(
    title: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    DdListRow(
        title = title,
        subtitle = subtitle,
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.testTag(tag),
        trailing = {
            DdSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                stateDescription = title,
            )
        },
    )
}

private val PERSONA_PACK_MIME_TYPES = arrayOf(
    "application/zip",
    "application/x-zip-compressed",
    "application/octet-stream",
)
