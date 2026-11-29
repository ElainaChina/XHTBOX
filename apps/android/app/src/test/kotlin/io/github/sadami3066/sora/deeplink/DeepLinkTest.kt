package io.github.sadami3066.sora.deeplink

import io.github.sadami3066.sora.isExternalViewIntakeScheme
import io.github.sadami3066.sora.ui.navigation.AppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkTest {
    @Test
    fun parsesChatSession() {
        assertEquals(DeepLink.Session("abc-123"), DeepLink.parse("sora://chat/abc-123"))
        assertEquals(
            DeepLink.Session("0f8fad5b-d9cb-469f-a165-70867728950e"),
            DeepLink.parse("sora://chat/0f8fad5b-d9cb-469f-a165-70867728950e"),
        )
    }

    @Test
    fun parsesRootPages() {
        val pages = mapOf(
            "sora://settings" to AppDestination.Settings,
            "sora://plugins" to AppDestination.Plugins,
            "sora://mcp" to AppDestination.Mcp,
            "sora://skills" to AppDestination.Skills,
            "sora://timers" to AppDestination.Timers,
            "sora://miniapp" to AppDestination.Miniapp,
        )
        pages.forEach { (raw, destination) ->
            assertEquals(raw, DeepLink.Page(destination), DeepLink.parse(raw))
        }
    }

    @Test
    fun parsesDetailPages() {
        assertEquals(
            DeepLink.Page(AppDestination.PluginPage("io.github.sadami3066.sora.sdk.foo", "home")),
            DeepLink.parse("sora://plugins/io.github.sadami3066.sora.sdk.foo/home"),
        )
        assertEquals(
            DeepLink.Page(AppDestination.MiniappDetail("abc_def-123")),
            DeepLink.parse("sora://miniapp/abc_def-123"),
        )
    }

    @Test
    fun parsesSettingsSubPages() {
        val pages = mapOf(
            "sora://settings/access" to AppDestination.SystemAccess,
            "sora://settings/personalization" to AppDestination.Personalization,
            "sora://settings/fonts" to AppDestination.Fonts,
            "sora://settings/assistant" to AppDestination.AndroidSettings,
            "sora://settings/chat" to AppDestination.ChatSettings,
        )
        pages.forEach { (raw, destination) ->
            assertEquals(raw, DeepLink.Page(destination), DeepLink.parse(raw))
        }
    }

    @Test
    fun parsesPluginCustomPath() {
        assertEquals(
            DeepLink.PluginPath("io.github.sadami3066.sora.sdk.mail", "thread/123"),
            DeepLink.parse("sora://plugins/io.github.sadami3066.sora.sdk.mail/thread/123"),
        )
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"accountId":"a1","threadId":"t1"}""".toByteArray())
        val link = DeepLink.parse("sora://plugins/demo/thread/123?args=$encoded") as DeepLink.PluginPath
        assertEquals("demo", link.pluginId)
        assertEquals("thread/123", link.path)
        assertEquals("a1", link.arguments["accountId"]?.toString()?.trim('"'))
        assertEquals("t1", link.arguments["threadId"]?.toString()?.trim('"'))
    }

    @Test
    fun rejectsInvalidPluginPaths() {
        listOf(
            "sora://plugins/demo/Thread/123",
            "sora://plugins/demo/thread/123?args=not-base64",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun parsesMiniappIdAtLengthLimit() {
        val id = "a".repeat(48)
        assertEquals(DeepLink.Page(AppDestination.MiniappDetail(id)), DeepLink.parse("sora://miniapp/$id"))
    }

    @Test
    fun allowsTrailingSlash() {
        assertEquals(DeepLink.Page(AppDestination.Settings), DeepLink.parse("sora://settings/"))
        assertEquals(DeepLink.Page(AppDestination.Plugins), DeepLink.parse("sora://plugins/"))
        assertEquals(
            DeepLink.Page(AppDestination.PluginPage("io.github.sadami3066.sora.sdk.foo", "home")),
            DeepLink.parse("sora://plugins/io.github.sadami3066.sora.sdk.foo/home/"),
        )
        assertEquals(DeepLink.Session("abc"), DeepLink.parse("sora://chat/abc/"))
    }

    @Test
    fun trimsRawAndDecodesId() {
        assertEquals(DeepLink.Page(AppDestination.Settings), DeepLink.parse("  sora://settings  "))
        assertEquals(DeepLink.Session("abc"), DeepLink.parse("sora://chat/%20abc%20"))
    }

    @Test
    fun acceptsCaseInsensitiveSchemeAndHost() {
        assertEquals(DeepLink.Page(AppDestination.Settings), DeepLink.parse("SORA://Settings"))
    }

    @Test
    fun rejectsOauthCallbacks() {
        assertNull(DeepLink.parse("sora://oauth"))
        assertNull(DeepLink.parse("sora://oauth/callback"))
        assertNull(DeepLink.parse("sora://oauth/callback?code=abc&state=xyz"))
    }

    @Test
    fun excludesSoraSchemeFromExternalViewIntake() {
        assertEquals(false, isExternalViewIntakeScheme("sora"))
        assertEquals(false, isExternalViewIntakeScheme("SORA"))
        assertEquals(true, isExternalViewIntakeScheme("content"))
        assertEquals(true, isExternalViewIntakeScheme("file"))
        assertEquals(true, isExternalViewIntakeScheme(null))
    }

    @Test
    fun rejectsUnknownRoutes() {
        listOf(
            "sora://unknown",
            "sora://chats/abc",
            "sora://providers",
            "sora://archived",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsOtherSchemes() {
        listOf(
            "http://chat/abc-123",
            "soras://settings",
            "absora://settings",
            "sora:settings",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsMalformedInput() {
        listOf(
            "",
            "   ",
            "not a link",
            "sora://",
            "sora:///chat/abc",
            "sora://plugins//",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsChatWithoutValidSessionId() {
        listOf(
            "sora://chat",
            "sora://chat/",
            "sora://chat/abc/def",
            "sora://chat//abc",
            "sora://chat/abc%2Fdef",
            "sora://chat/a%20b",
            "sora://chat/%00",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsInvalidPluginIds() {
        listOf(
            "sora://plugins/%20",
            "sora://plugins/a%20b",
            "sora://plugins/a%2Fb",
            "sora://plugins/a",
            "sora://plugins//feishu",
            "sora://plugins/a/%20",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsInvalidMiniappIds() {
        listOf(
            "sora://miniapp/ABC",
            "sora://miniapp/-abc",
            "sora://miniapp/a.b",
            "sora://miniapp/a%20b",
            "sora://miniapp/" + "a".repeat(49),
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }

    @Test
    fun rejectsExtraPathSegments() {
        listOf(
            "sora://settings/runtime",
            "sora://mcp/extra",
            "sora://skills/a/b",
            "sora://timers/a",
            "sora://miniapp/a/b",
        ).forEach { raw -> assertNull(raw, DeepLink.parse(raw)) }
    }
}
