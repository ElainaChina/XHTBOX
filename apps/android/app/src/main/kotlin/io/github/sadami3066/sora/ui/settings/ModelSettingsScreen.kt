package io.github.sadami3066.sora.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdSegmentedControl
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors

enum class ModelSettingsTab { PROVIDERS, LOCAL }

/**
 * 模型设置：顶部两个 tab 切换「服务商」与「本地模型」。
 * 两个 tab 复用原有页面内容，服务商配置不改动任何存储结构。
 */
@Composable
fun ModelSettingsScreen(
    initialTab: ModelSettingsTab,
    onBack: () -> Unit,
    providersContent: @Composable () -> Unit,
    localContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    DdPageScaffold(
        topBar = {
            DdIconButton(
                icon = DdIcons.ArrowLeft,
                onClick = onBack,
                contentDescription = stringResource(R.string.settings_back),
                tint = colors.ink,
                iconSize = 21.dp,
            )
            Text(
                text = stringResource(R.string.model_settings_title),
                style = DdType.heading,
                color = colors.ink,
                modifier = Modifier.padding(start = 4.dp),
            )
        },
        modifier = modifier,
    ) {
        Column(Modifier.weight(1f)) {
            DdSegmentedControl(
                options = ModelSettingsTab.entries,
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DdSpacing.ScreenHorizontal, vertical = DdSpacing.Xs),
                label = {
                    stringResource(
                        when (it) {
                            ModelSettingsTab.PROVIDERS -> R.string.model_settings_tab_providers
                            ModelSettingsTab.LOCAL -> R.string.model_settings_tab_local
                        },
                    )
                },
            )
            Box(Modifier.weight(1f)) {
                when (tab) {
                    ModelSettingsTab.PROVIDERS -> providersContent()
                    ModelSettingsTab.LOCAL -> localContent()
                }
            }
        }
    }
}
