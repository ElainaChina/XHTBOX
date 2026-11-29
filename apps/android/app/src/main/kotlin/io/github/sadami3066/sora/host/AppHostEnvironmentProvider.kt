package io.github.sadami3066.sora.host

import io.github.sadami3066.sora.runtime.host.HostAccess
import io.github.sadami3066.sora.runtime.host.HostAccessController
import io.github.sadami3066.sora.runtime.host.HostEnvironment
import io.github.sadami3066.sora.runtime.host.HostEnvironmentProvider

class AppHostEnvironmentProvider(
    private val accessController: HostAccessController,
    private val local: HostEnvironment,
    private val adb: HostEnvironment,
    private val root: HostEnvironment,
) : HostEnvironmentProvider {
    override fun current(): HostEnvironment = when (accessController.state.value.effective) {
        HostAccess.LOCAL -> local
        HostAccess.ADB -> adb
        HostAccess.ROOT -> root
    }
}
