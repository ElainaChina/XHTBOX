package io.github.sadami3066.sora.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRoutesTest {
    private val allDestinations = listOf(
        AppDestination.Chat,
        AppDestination.Settings,
        AppDestination.Providers,
        AppDestination.ProviderDetail("deepseek"),
        AppDestination.Archived,
        AppDestination.Mcp,
        AppDestination.SystemAccess,
        AppDestination.Personalization,
        AppDestination.Fonts,
        AppDestination.ChatSettings,
        AppDestination.Privacy,
        AppDestination.AndroidSettings,
        AppDestination.AgentSettings,
        AppDestination.MemorySettings,
        AppDestination.LocalModels,
        AppDestination.ModelSettings(),
        AppDestination.WebSearch,
        AppDestination.Search,
        AppDestination.Skills,
        AppDestination.Timers,
        AppDestination.Plugins,
        AppDestination.Relay,
        AppDestination.PluginPage("demo-plugin", "home"),
        AppDestination.WorkspaceSettings("workspace-1"),
        AppDestination.SuperTeam,
        AppDestination.WorkerMonitor("wrk-1"),
    )
    private val detailDestinations = allDestinations.filter {
        it is AppDestination.PluginPage
    }
    private val rootDestinations = allDestinations - detailDestinations.toSet()

    @Test
    fun allRoutesRoundTripThroughRouteKey() {
        assertEquals(26, allDestinations.size)
        allDestinations.forEach { assertEquals(it, AppDestination.fromRouteKey(it.routeKey)) }
    }

    @Test
    fun agentSettingsRouteUsesSettingsAgentKey() {
        assertEquals("settings/agent", AppDestination.AgentSettings.routeKey)
        assertEquals(AppDestination.AgentSettings, AppDestination.fromRouteKey("settings/agent"))
        assertEquals(listOf(AppDestination.AgentSettings), deepLinkStack(AppDestination.AgentSettings))
    }

    @Test
    fun routeSpecKeepsRouteKeyAndDepthForEveryRoute() {
        allDestinations.forEach { destination ->
            val spec = routeSpec(destination)
            assertEquals(destination.routeKey, spec.routeKey)
            assertEquals(destination.depth, spec.depth)
            assertEquals(spec, routeSpec(destination.routeKey))
        }
    }

    @Test
    fun detailRoutesDeclareParentRouteKey() {
        assertEquals("plugins", routeSpec(AppDestination.PluginPage("demo-plugin", "home")).parentRouteKey)
    }

    @Test
    fun rootRoutesDeclareNoParentRouteKey() {
        rootDestinations.forEach { assertNull(routeSpec(it).parentRouteKey) }
    }

    @Test
    fun pluginPageDeepLinkAddsPluginsParent() {
        assertEquals(
            listOf(AppDestination.Plugins, AppDestination.PluginPage("demo-plugin", "home")),
            deepLinkStack(AppDestination.PluginPage("demo-plugin", "home")),
        )
    }

    @Test
    fun rootRoutesDeepLinkToSingleEntry() {
        rootDestinations.forEach { assertEquals(listOf(it), deepLinkStack(it)) }
    }

    @Test
    fun unknownRouteKeyHasNoSpecAndEmptyDeepLinkStack() {
        assertNull(routeSpec("bogus/route"))
        assertTrue(deepLinkStack("bogus/route").isEmpty())
        assertNotNull(routeSpec(AppDestination.Chat.routeKey))
    }

    @Test
    fun modelSettingsRouteOpensLocalTabWhenRequested() {
        assertEquals("settings/models", AppDestination.ModelSettings().routeKey)
        assertEquals(AppDestination.ModelSettings(), AppDestination.fromRouteKey("settings/models"))
        assertEquals(
            AppDestination.ModelSettings("local"),
            AppDestination.fromRouteKey("settings/models?tab=local"),
        )
    }

    @Test
    fun remoteFilesRouteRoundTripsWithSpecialCharactersAndRejectsMalformedKeys() {
        val destination = AppDestination.RemoteFiles(
            deviceId = "dev-1",
            deviceName = "MacBook / Pro",
            botId = "pi",
            botName = "Sora",
        )
        assertEquals(destination, AppDestination.fromRouteKey(destination.routeKey))
        assertNull(AppDestination.fromRouteKey("remote-files/only-one"))
        assertNull(AppDestination.fromRouteKey("remote-files/a/b/c"))
    }

    @Test
    fun superRoutesRoundTripAndRejectMalformedWorkerMonitorKey() {
        assertEquals(AppDestination.SuperTeam, AppDestination.fromRouteKey("super/team"))
        val monitor = AppDestination.WorkerMonitor("wrk-a/b:c")
        assertEquals(monitor, AppDestination.fromRouteKey(monitor.routeKey))
        assertNull(AppDestination.fromRouteKey("super/worker/"))
    }
}
