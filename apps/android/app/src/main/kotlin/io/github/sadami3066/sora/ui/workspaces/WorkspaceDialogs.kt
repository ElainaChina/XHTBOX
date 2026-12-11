package io.github.sadami3066.sora.ui.workspaces

import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.ui.common.AvatarCropDialog
import io.github.sadami3066.sora.ui.common.BotAvatarPresets
import io.github.sadami3066.sora.ui.common.BotPresetAvatarGrid
import io.github.sadami3066.sora.ui.common.PiBrandMark
import io.github.sadami3066.sora.ui.common.rememberHapticFeedback
import io.github.sadami3066.sora.data.isSharedStorageGranted
import io.github.sadami3066.sora.data.mountDisplayPath
import io.github.sadami3066.sora.design.DdDialog
import io.github.sadami3066.sora.design.DdIcon
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdListRow
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdSpinner
import io.github.sadami3066.sora.design.DdTextAction
import io.github.sadami3066.sora.design.DdTextField
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors

private const val MAX_WORKSPACE_NAME_LENGTH = 40
private const val MAX_INTRO_LENGTH = 200
private const val MAX_PERSONA_MOOD_LENGTH = 200
private const val MAX_PERSONA_PREFERENCES_LENGTH = 2_000

data class RemoteHostTarget(
    val deviceId: String,
    val deviceName: String,
)

@Composable
fun WorkspaceCreateDialog(
    existingNames: List<String>,
    privateDirectory: String,
    remoteTargets: List<RemoteHostTarget> = emptyList(),
    remoteBotNamesByDevice: Map<String, List<String>> = emptyMap(),
    initialTargetDeviceId: String? = null,
    submitting: Boolean = false,
    remoteError: String? = null,
    onConfirm: (String, String?, Bitmap?, String?) -> Unit,
    onConfirmRemote: ((RemoteHostTarget, String, Bitmap?, String?) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var intro by rememberSaveable { mutableStateOf("") }
    var selectedDeviceId by rememberSaveable(initialTargetDeviceId) {
        mutableStateOf(initialTargetDeviceId)
    }
    var avatar by remember { mutableStateOf<Bitmap?>(null) }
    var selectedPresetId by rememberSaveable { mutableStateOf<String?>(null) }
    var cropSource by rememberSaveable { mutableStateOf<String?>(null) }
    var submitted by remember { mutableStateOf(false) }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropSource = uri.toString()
    }
    var useSharedStorage by rememberSaveable { mutableStateOf(false) }
    var sharedDirectory by rememberSaveable { mutableStateOf<String?>(null) }
    var sharedStorageGranted by remember { mutableStateOf(isSharedStorageGranted()) }
    var pickFailed by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val pickDirectory = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val documentId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            val directory = sharedStorageDirectory(uri.authority, documentId)
            pickFailed = directory == null
            if (directory != null) {
                sharedDirectory = directory
                useSharedStorage = true
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        sharedStorageGranted = isSharedStorageGranted()
        onPauseOrDispose {}
    }
    val selectedTarget = remoteTargets.firstOrNull { it.deviceId == selectedDeviceId }
    val selectedRemoteOffline = selectedDeviceId != null && selectedTarget == null
    val activeExistingNames = if (selectedDeviceId == null) {
        existingNames
    } else {
        remoteBotNamesByDevice[selectedDeviceId].orEmpty()
    }
    val nameError = workspaceNameError(name, activeExistingNames)
    val effectiveError = remoteError ?: if (selectedRemoteOffline) {
        stringResource(R.string.drawer_remote_device_offline)
    } else {
        null
    }
    val submit: () -> Unit = {
        if (!submitting) {
            submitted = true
            if (nameError == null && !selectedRemoteOffline) {
                val target = selectedTarget
                if (target != null && onConfirmRemote != null) {
                    onConfirmRemote(
                        target,
                        name.trim(),
                        avatar,
                        intro.trim().takeIf { it.isNotEmpty() },
                    )
                } else if (selectedDeviceId == null) {
                    onConfirm(
                        name.trim(),
                        sharedDirectory.takeIf { useSharedStorage },
                        avatar,
                        intro.trim().takeIf { it.isNotEmpty() },
                    )
                }
            }
        }
    }
    DdDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        modifier = Modifier.testTag("workspace_create_dialog"),
        title = stringResource(R.string.bot_create),
        content = {
            Column {
                WorkspaceNameField(
                    value = name,
                    onValueChange = { name = it },
                    error = nameError,
                    submitted = submitted,
                    focusRequester = focusRequester,
                    onDone = { submit() },
                )
                Spacer(Modifier.height(18.dp))
                BotAvatarField(
                    avatar = avatar,
                    selectedPresetId = selectedPresetId,
                    onSelectPreset = { presetId ->
                        selectedPresetId = presetId
                        avatar = BotAvatarPresets.loadAssetAndroidBitmap(context, presetId, colors.dark)
                    },
                    onChoose = {
                        pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onUseDefault = {
                        selectedPresetId = null
                        avatar = null
                    },
                )
                Spacer(Modifier.height(18.dp))
                DdSectionLabel(stringResource(R.string.bot_intro))
                Spacer(Modifier.height(6.dp))
                DdTextField(
                    value = intro,
                    onValueChange = { value -> if (value.length <= MAX_INTRO_LENGTH) intro = value },
                    placeholder = stringResource(R.string.bot_intro_placeholder),
                    testTag = "bot_intro_input",
                )
                if ((remoteTargets.isNotEmpty() || selectedDeviceId != null) && onConfirmRemote != null) {
                    Spacer(Modifier.height(18.dp))
                    DdSectionLabel(stringResource(R.string.workspace_device_label))
                    Spacer(Modifier.height(6.dp))
                    DdListRow(
                        title = stringResource(R.string.workspace_device_local),
                        modifier = Modifier.testTag("workspace_device_local"),
                        onClick = { if (!submitting) selectedDeviceId = null },
                        trailing = if (selectedDeviceId == null) {
                            { DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp) }
                        } else {
                            null
                        },
                    )
                    remoteTargets.forEach { target ->
                        DdRowDivider()
                        DdListRow(
                            title = target.deviceName,
                            modifier = Modifier.testTag("workspace_device_${target.deviceId}"),
                            onClick = { if (!submitting) selectedDeviceId = target.deviceId },
                            trailing = if (selectedTarget?.deviceId == target.deviceId) {
                                { DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp) }
                            } else {
                                null
                            },
                        )
                    }
                }
                if (selectedDeviceId == null) {
                    Spacer(Modifier.height(18.dp))
                    DdSectionLabel(stringResource(R.string.workspace_directory_label))
                    Spacer(Modifier.height(6.dp))
                    DdListRow(
                        title = stringResource(R.string.workspace_directory_private),
                        modifier = Modifier.testTag("workspace_directory_private"),
                        onClick = {
                            useSharedStorage = false
                            pickFailed = false
                        },
                        trailing = if (!useSharedStorage) {
                            { DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp) }
                        } else {
                            null
                        },
                    )
                    DdRowDivider()
                    DdListRow(
                        title = stringResource(R.string.workspace_directory_public),
                        subtitle = when {
                            !sharedStorageGranted -> stringResource(R.string.workspace_directory_permission)
                            sharedDirectory != null -> mountDisplayPath(sharedDirectory.orEmpty())
                            else -> stringResource(R.string.workspace_directory_choose)
                        },
                        modifier = Modifier.testTag("workspace_directory_public"),
                        onClick = {
                            if (sharedStorageGranted) {
                                pickFailed = false
                                pickDirectory.launch(null)
                            } else {
                                openAllFilesAccess(context)
                            }
                        },
                        showChevron = true,
                        trailing = if (useSharedStorage) {
                            { DdIcon(icon = DdIcons.Check, tint = colors.accent, size = 18.dp) }
                        } else {
                            null
                        },
                    )
                    val directoryMessage = when {
                        pickFailed -> R.string.workspace_directory_invalid
                        else -> null
                    }
                    if (directoryMessage != null) {
                        Text(
                            text = stringResource(directoryMessage),
                            modifier = Modifier
                                .padding(start = 2.dp, top = 10.dp)
                                .testTag("workspace_directory_error"),
                            style = DdType.bodySmall,
                            color = colors.danger,
                        )
                    }
                }
                if (effectiveError != null) {
                    Text(
                        text = effectiveError,
                        modifier = Modifier
                            .padding(start = 2.dp, top = 10.dp)
                            .testTag("workspace_create_remote_error"),
                        style = DdType.bodySmall,
                        color = colors.danger,
                    )
                }
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                enabled = !submitting,
                color = colors.inkSecondary,
            )
            if (submitting) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    DdSpinner(size = 16.dp)
                }
            } else {
                DdTextAction(
                    text = stringResource(R.string.workspace_create_confirm),
                    onClick = { submit() },
                    enabled = !selectedRemoteOffline,
                    modifier = Modifier.testTag("workspace_name_confirm"),
                )
            }
        },
    )
    cropSource?.let { raw ->
        AvatarCropDialog(
            source = Uri.parse(raw),
            onDismiss = { cropSource = null },
            onCropped = {
                selectedPresetId = null
                avatar = it
                cropSource = null
            },
        )
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
private fun BotAvatarField(
    avatar: Bitmap?,
    hasExistingAvatar: Boolean = false,
    selectedPresetId: String? = null,
    onSelectPreset: ((String) -> Unit)? = null,
    onChoose: () -> Unit,
    onUseDefault: () -> Unit,
) {
    Column {
        DdSectionLabel(stringResource(R.string.bot_avatar))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val image = remember(avatar) { avatar?.asImageBitmap() }
            if (image != null) {
                if (selectedPresetId != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        modifier = Modifier.size(50.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.dp, soraColors().hairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = image,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            } else {
                PiBrandMark(size = 44.dp)
            }
            Spacer(Modifier.width(12.dp))
            DdTextAction(
                text = stringResource(if (avatar == null && !hasExistingAvatar) R.string.bot_avatar_choose else R.string.bot_avatar_change),
                onClick = onChoose,
                modifier = Modifier.weight(1f).testTag("bot_avatar_choose"),
            )
            if (avatar != null || hasExistingAvatar) {
                DdTextAction(
                    text = stringResource(R.string.bot_avatar_use_default),
                    onClick = onUseDefault,
                    modifier = Modifier.testTag("bot_avatar_use_default"),
                )
            }
        }
        if (onSelectPreset != null) {
            Spacer(Modifier.height(12.dp))
            BotPresetAvatarGrid(
                selectedPresetId = selectedPresetId,
                onSelect = onSelectPreset,
            )
        }
    }
}

@Composable
fun BotIntroDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    var intro by rememberSaveable(initial) { mutableStateOf(initial) }
    DdDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("bot_intro_dialog"),
        title = stringResource(R.string.bot_intro),
        content = {
            Column {
                DdTextField(
                    value = intro,
                    onValueChange = { value -> if (value.length <= MAX_INTRO_LENGTH) intro = value },
                    placeholder = stringResource(R.string.bot_intro_placeholder),
                    testTag = "bot_intro_dialog_input",
                )
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                color = colors.inkSecondary,
            )
            DdTextAction(
                text = stringResource(R.string.workspace_name_confirm),
                onClick = { onConfirm(intro.trim()) },
                modifier = Modifier.testTag("bot_intro_confirm"),
            )
        },
    )
}

@Composable
fun BotPersonaStateDialog(
    initialMood: String,
    initialPreferences: List<String>,
    onConfirm: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    var mood by rememberSaveable(initialMood) {
        mutableStateOf(initialMood.take(MAX_PERSONA_MOOD_LENGTH))
    }
    var preferencesText by rememberSaveable(initialPreferences) {
        mutableStateOf(initialPreferences.joinToString("\n"))
    }
    DdDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("bot_persona_state_dialog"),
        title = stringResource(R.string.bot_persona_state_title),
        content = {
            Column {
                Text(
                    text = stringResource(R.string.bot_persona_state_mood_label),
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
                Spacer(Modifier.height(8.dp))
                DdTextField(
                    value = mood,
                    onValueChange = { value ->
                        if (value.length <= MAX_PERSONA_MOOD_LENGTH) mood = value
                    },
                    placeholder = stringResource(R.string.bot_persona_state_mood_placeholder),
                    testTag = "bot_persona_state_mood_input",
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.bot_persona_state_preferences_label),
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
                Spacer(Modifier.height(8.dp))
                DdTextField(
                    value = preferencesText,
                    onValueChange = { value ->
                        if (value.length <= MAX_PERSONA_PREFERENCES_LENGTH) preferencesText = value
                    },
                    placeholder = stringResource(R.string.bot_persona_state_preferences_placeholder),
                    singleLine = false,
                    testTag = "bot_persona_state_preferences_input",
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.bot_persona_state_preferences_hint),
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                )
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                color = colors.inkSecondary,
            )
            DdTextAction(
                text = stringResource(R.string.workspace_name_confirm),
                onClick = {
                    onConfirm(
                        mood.trim(),
                        preferencesText.lineSequence()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .toList(),
                    )
                },
                modifier = Modifier.testTag("bot_persona_state_confirm"),
            )
        },
    )
}

@Composable
fun BotAvatarSheet(
    hasCustomAvatar: Boolean,
    currentPresetId: String? = null,
    onSelectPreset: ((String) -> Unit)? = null,
    onChooseImage: () -> Unit,
    onUseDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    DdDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("bot_avatar_sheet"),
        title = stringResource(R.string.bot_avatar),
        content = {
            Column {
                if (onSelectPreset != null) {
                    BotPresetAvatarGrid(
                        selectedPresetId = currentPresetId,
                        onSelect = { presetId ->
                            onDismiss()
                            onSelectPreset(presetId)
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                }
                DdListRow(
                    title = stringResource(R.string.bot_avatar_choose),
                    modifier = Modifier.testTag("bot_avatar_sheet_choose"),
                    onClick = {
                        onDismiss()
                        onChooseImage()
                    },
                    showChevron = true,
                )
                if (hasCustomAvatar) {
                    DdRowDivider()
                    DdListRow(
                        title = stringResource(R.string.bot_avatar_use_default),
                        modifier = Modifier.testTag("bot_avatar_sheet_default"),
                        onClick = {
                            onDismiss()
                            onUseDefault()
                        },
                        showChevron = true,
                    )
                }
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                color = colors.inkSecondary,
            )
        },
    )
}

@Composable
fun WorkspaceNameDialog(
    initial: String,
    existingNames: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    var submitted by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val error = workspaceNameError(name, existingNames, preset = initial.trim())
    val submit: () -> Unit = {
        submitted = true
        if (error == null) onConfirm(name.trim())
    }
    DdDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("workspace_name_dialog"),
        title = stringResource(R.string.workspace_rename_title),
        content = {
            WorkspaceNameField(
                value = name,
                onValueChange = { name = it },
                error = error,
                submitted = submitted,
                focusRequester = focusRequester,
                onDone = { submit() },
            )
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                color = colors.inkSecondary,
            )
            DdTextAction(
                text = stringResource(R.string.workspace_name_confirm),
                onClick = { submit() },
                modifier = Modifier.testTag("workspace_name_confirm"),
            )
        },
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
private fun WorkspaceNameField(
    value: String,
    onValueChange: (String) -> Unit,
    error: Int?,
    submitted: Boolean,
    focusRequester: FocusRequester,
    onDone: () -> Unit,
) {
    val colors = soraColors()
    Column {
        DdTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = stringResource(R.string.workspace_name_placeholder),
            focusRequester = focusRequester,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onDone = onDone,
            testTag = "workspace_name_input",
        )
        if (submitted && error != null) {
            Text(
                text = stringResource(error),
                modifier = Modifier
                    .padding(start = 2.dp, top = 10.dp)
                    .testTag("workspace_name_error"),
                style = DdType.bodySmall,
                color = colors.danger,
            )
        }
    }
}

private fun workspaceNameError(name: String, existingNames: List<String>, preset: String? = null): Int? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> R.string.workspace_name_error_empty
        trimmed.length > MAX_WORKSPACE_NAME_LENGTH -> R.string.workspace_name_error_too_long
        existingNames.any { existing ->
            existing.equals(trimmed, ignoreCase = true) &&
                (preset == null || !existing.equals(preset, ignoreCase = true))
        } -> R.string.workspace_name_error_duplicate

        else -> null
    }
}

private fun openAllFilesAccess(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val intent = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
    runCatching { context.startActivity(intent) }
}

@Composable
fun DeleteWorkspaceDialog(
    name: String,
    sessionCount: Int,
    isRemote: Boolean = false,
    submitting: Boolean = false,
    errorMessage: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = soraColors()
    val haptic = rememberHapticFeedback()
    DdDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        modifier = Modifier.testTag("workspace_delete_dialog"),
        title = stringResource(R.string.workspace_delete_title),
        content = {
            Column {
                Text(
                    text = when {
                        isRemote -> stringResource(R.string.workspace_delete_remote_message, name)
                        sessionCount > 0 -> stringResource(R.string.workspace_delete_message, name, sessionCount)
                        else -> stringResource(R.string.workspace_delete_message_empty, name)
                    },
                    style = DdType.bodySmall,
                    color = colors.inkSecondary,
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .testTag("workspace_delete_error"),
                        style = DdType.bodySmall,
                        color = colors.danger,
                    )
                }
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.drawer_cancel),
                onClick = onDismiss,
                enabled = !submitting,
                color = colors.inkSecondary,
            )
            if (submitting) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    DdSpinner(size = 16.dp)
                }
            } else {
                DdTextAction(
                    text = stringResource(R.string.workspace_delete_confirm),
                    onClick = {
                        haptic(HapticFeedbackType.Reject)
                        onConfirm()
                    },
                    modifier = Modifier.testTag("workspace_delete_confirm"),
                    color = colors.danger,
                )
            }
        },
    )
}
