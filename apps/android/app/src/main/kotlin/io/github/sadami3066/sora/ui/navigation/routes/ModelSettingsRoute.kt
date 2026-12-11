package io.github.sadami3066.sora.ui.navigation.routes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sadami3066.sora.core.AppDependencies
import io.github.sadami3066.sora.localmodel.LocalModelManager
import io.github.sadami3066.sora.runtime.ModelConfig
import io.github.sadami3066.sora.runtime.ThinkingLevel
import io.github.sadami3066.sora.ui.localmodel.LocalModelScreen
import io.github.sadami3066.sora.ui.navigation.AppDestination
import io.github.sadami3066.sora.ui.navigation.AppNavigator
import io.github.sadami3066.sora.ui.settings.ModelSettingsScreen
import io.github.sadami3066.sora.ui.settings.ModelSettingsTab
import io.github.sadami3066.sora.ui.settings.ProviderListScreen
import kotlinx.coroutines.launch

/** 「模型设置」：服务商 tab 沿用原有 ProviderListScreen，本地模型 tab 沿用 LocalModelScreen。 */
@Composable
internal fun ModelSettingsRoute(
    dependencies: AppDependencies,
    navigator: AppNavigator,
    configuredProviderIds: Set<String>,
    initialTab: ModelSettingsTab,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val catalogRevision by dependencies.providerCatalog.revision.collectAsStateWithLifecycle()
    val defaultModel by dependencies.modelConfigStore.config.collectAsStateWithLifecycle(initialValue = ModelConfig())
    val customProviders by dependencies.customProviderStore.entries.collectAsStateWithLifecycle(initialValue = emptyList())
    val customProviderIds = remember(customProviders) { customProviders.map { it.id }.toSet() }
    val providers = remember(catalogRevision) { dependencies.providerCatalog.summaries }
    val modelsByProvider = remember(configuredProviderIds, catalogRevision) {
        configuredProviderIds.associateWith { id -> dependencies.providerCatalog.models(id) }
    }
    ModelSettingsScreen(
        initialTab = initialTab,
        onBack = onBack,
        providersContent = {
            ProviderListScreen(
                providers = providers,
                customProviderIds = customProviderIds,
                configuredProviderIds = configuredProviderIds,
                onBack = onBack,
                onAddCustomProvider = { navigator.push(AppDestination.CustomProviderEditor()) },
                onProviderClick = { id ->
                    if (id in customProviderIds) {
                        navigator.push(AppDestination.CustomProviderEditor(id))
                    } else {
                        navigator.push(AppDestination.ProviderDetail(id))
                    }
                },
                defaultModel = defaultModel,
                modelsByProvider = modelsByProvider,
                onSelectDefaultModel = { providerId, modelId ->
                    scope.launch {
                        val current = dependencies.modelConfigStore.read()
                        val resolved = dependencies.providerCatalog.resolveConfig(
                            ModelConfig(providerId = providerId, modelId = modelId, thinkingLevel = current.thinkingLevel),
                        )
                        dependencies.modelConfigStore.save(resolved)
                    }
                },
                embedded = true,
            )
        },
        localContent = {
            LocalModelScreen(
                onBack = onBack,
                embedded = true,
                onModelActivated = { spec ->
                    scope.launch {
                        // 激活即设为默认对话模型；服务商条目由服务启动后注册，
                        // 若服务未运行则 AppShell 不会采纳该配置，无副作用。
                        dependencies.modelConfigStore.save(
                            ModelConfig(
                                providerId = LocalModelManager.LOCAL_PROVIDER_ID,
                                modelId = spec.id,
                                thinkingLevel = ThinkingLevel.OFF,
                            ),
                        )
                    }
                },
            )
        },
    )
}
