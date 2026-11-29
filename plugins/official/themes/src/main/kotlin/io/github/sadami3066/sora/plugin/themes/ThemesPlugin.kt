package io.github.sadami3066.sora.plugin.themes

import io.github.sadami3066.sora.plugin.api.SoraPlugin
import io.github.sadami3066.sora.plugin.api.PluginAvailability
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.available

class ThemesPlugin : SoraPlugin {
    override suspend fun availability(host: PluginHost): PluginAvailability = available()
}
