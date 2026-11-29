package io.github.sadami3066.sora.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.WebSearchSettingsStore
import io.github.sadami3066.sora.design.DdDialog
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdListRow
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdTextAction
import io.github.sadami3066.sora.design.DdTextField
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.ui.common.webSearchProviderName

@Composable
fun WebSearchSettingsScreen(
    configured: Map<String, Boolean>,
    onSave: (String, String) -> Unit,
    onClear: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    var editing by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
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
        modifier = modifier.testTag("web_search_settings"),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DdSpacing.ScreenHorizontal),
        ) {
            Text(
                text = stringResource(R.string.web_search_title),
                style = DdType.pageTitle,
                color = colors.ink,
            )
            Spacer(Modifier.height(DdSpacing.Xl))
            val providers = listOf(
                WebSearchSettingsStore.DEEPSEEK,
                WebSearchSettingsStore.EXA,
                WebSearchSettingsStore.TAVILY,
                WebSearchSettingsStore.BRAVE,
                WebSearchSettingsStore.SERPER,
            )
            DdGroupCard {
                providers.forEachIndexed { index, id ->
                    if (index > 0) DdRowDivider(leadingInset = DdSpacing.RowHorizontal)
                    WebSearchProviderEntry(
                        id = id,
                        configured = configured[id] == true,
                        onEdit = {
                            draft = ""
                            editing = id
                        },
                    )
                }
            }
            Spacer(Modifier.height(DdSpacing.Huge))
        }
    }
    val provider = editing
    if (provider != null) {
        DdDialog(
            onDismissRequest = {
                draft = ""
                editing = null
            },
            title = stringResource(webSearchProviderName(provider)),
            content = {
                Column {
                    DdTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = stringResource(R.string.web_search_key_hint),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        visualTransformation = PasswordVisualTransformation(),
                        testTag = "web_search_key_$provider",
                    )
                    if (configured[provider] == true) {
                        Spacer(Modifier.height(DdSpacing.Md))
                        DdTextAction(
                            text = stringResource(R.string.web_search_clear),
                            onClick = {
                                onClear(provider)
                                draft = ""
                                editing = null
                            },
                            color = colors.warning,
                        )
                    }
                }
            },
            actions = {
                DdTextAction(
                    text = stringResource(R.string.web_search_cancel),
                    onClick = {
                        draft = ""
                        editing = null
                    },
                    color = colors.inkSecondary,
                )
                DdTextAction(
                    text = stringResource(R.string.web_search_save),
                    onClick = {
                        val value = draft.trim()
                        if (value.isNotEmpty()) {
                            onSave(provider, value)
                            draft = ""
                            editing = null
                        }
                    },
                )
            },
        )
    }
}

@Composable
private fun WebSearchProviderEntry(
    id: String,
    configured: Boolean,
    onEdit: () -> Unit,
) {
    DdListRow(
        title = stringResource(webSearchProviderName(id)),
        value = stringResource(if (configured) R.string.web_search_configured else R.string.web_search_not_configured),
        onClick = onEdit,
        modifier = Modifier.testTag("web_search_$id"),
    )
}
