package io.github.sadami3066.sora.plugin.host.extensions.device

import android.content.Context
import io.github.sadami3066.sora.adb.AdbBootstrap
import io.github.sadami3066.sora.data.update.AndroidUpdateInstaller
import io.github.sadami3066.sora.data.update.UpdateInstaller
import io.github.sadami3066.sora.plugin.api.BackgroundService
import io.github.sadami3066.sora.plugin.api.ClipboardService
import io.github.sadami3066.sora.plugin.api.ComponentService
import io.github.sadami3066.sora.plugin.api.DeviceService
import io.github.sadami3066.sora.plugin.api.IntentsService
import io.github.sadami3066.sora.plugin.api.PackageService
import io.github.sadami3066.sora.plugin.api.PermissionService
import io.github.sadami3066.sora.plugin.api.PrivilegeService
import io.github.sadami3066.sora.plugin.host.interaction.PluginInteraction
import io.github.sadami3066.sora.runtime.host.HostAccessState
import io.github.sadami3066.sora.shell.RootShell
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

internal data class DevicePluginServices(
    val device: DeviceService,
    val clipboard: ClipboardService,
    val permissions: PermissionService,
    val packages: PackageService,
    val privilege: PrivilegeService,
    val intents: IntentsService,
    val components: ComponentService,
    val background: BackgroundService,
)

internal data class DeviceServiceDeps(
    val context: Context,
    val appContext: Context,
    val scope: CoroutineScope,
    val pluginId: String,
    val pluginDataDir: File,
    val pluginCacheDir: File,
    val rootDir: File,
    val interaction: PluginInteraction,
    val rootShell: RootShell,
    val adb: AdbBootstrap,
    val hostAccess: StateFlow<HostAccessState>,
    val launchPluginActivity: (pluginId: String, pageId: String, arguments: JsonObject, newTask: Boolean) -> Boolean,
    val installationId: suspend () -> String = { "" },
    val pluginEnabled: ((String) -> Boolean)? = null,
    val firstPageId: String? = null,
    val updateInstaller: UpdateInstaller = AndroidUpdateInstaller(appContext),
)

internal fun buildDevicePluginServices(deps: DeviceServiceDeps): DevicePluginServices {
    deps.pluginDataDir.mkdirs()
    deps.pluginCacheDir.mkdirs()
    deps.rootDir.mkdirs()
    val privilege = PrivilegeExecutor(deps)
    return DevicePluginServices(
        device = DevicePluginService(deps),
        clipboard = ClipboardPluginService(deps.appContext),
        permissions = PermissionPluginService(deps),
        packages = PackagePluginService(deps, privilege),
        privilege = PrivilegePluginService(deps, privilege),
        intents = IntentsPluginService(deps),
        components = ComponentsPluginService(deps),
        background = BackgroundPluginService(deps),
    )
}
