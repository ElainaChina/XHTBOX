package io.github.sadami3066.sora.plugin.host

import io.github.sadami3066.sora.plugin.api.LocalizedText
import io.github.sadami3066.sora.plugin.api.PluginCapability
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.PluginManifest
import io.github.sadami3066.sora.plugin.api.assetIcon
import io.github.sadami3066.sora.plugin.host.external.HostPluginManifest
import io.github.sadami3066.sora.plugin.host.external.hostLocalizedText
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal fun testManifest(id: String, version: String = "1.0.0"): HostPluginManifest = HostPluginManifest(
    id = id,
    version = version,
    name = hostLocalizedText("name"),
    summary = hostLocalizedText("summary"),
    icon = assetIcon("icon.png"),
    capabilities = PluginCapability.ALL.toSet(),
)

internal fun testPluginHost(
    manifest: PluginManifest,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
): PluginHost =
    Proxy.newProxyInstance(
        PluginHost::class.java.classLoader,
        arrayOf(PluginHost::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getManifest" -> manifest
            "getDataDir" -> File("/tmp/sora-plugin-test/data")
            "getAssetsDir" -> File("/tmp/sora-plugin-test/assets")
            "getScope" -> scope
            "text" -> (args?.getOrNull(0) as? LocalizedText)?.resolve().orEmpty()
            else -> error("test host does not implement ${method.name}")
        }
    } as PluginHost
