package io.github.sadami3066.sora.ui.common

import java.io.File
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotAvatarPresetsTest {
    @Test
    fun bundlesAllTransparentSoraBotsUnderAvatarCodecLimitAndMatchesHashes() {
        val assetsDir = listOf(
            File("src/main/assets/bots"),
            File("apps/android/app/src/main/assets/bots"),
        ).firstOrNull { it.isDirectory } ?: error("Could not locate Android assets/bots directory")

        assertEquals(12, BotAvatarPresets.ALL.size)
        for (preset in BotAvatarPresets.ALL) {
            for (variant in listOf("aether", "astra")) {
                val file = File(assetsDir, "${preset.id}-$variant.png")
                assertTrue("Missing ${file.path}", file.isFile)
                val bytes = file.readBytes()
                val dataUrl = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
                assertTrue("Data URL exceeds 48000 chars for ${file.name}", dataUrl.length <= 48_000)
                assertEquals(preset.id, BotAvatarPresets.detectPresetId(dataUrl))
                assertEquals(preset.id, BotAvatarPresets.detectPresetId("/data/bot-avatars/preset-${preset.id}-$variant.png"))
            }
        }
    }

    @Test
    fun assignsCloudToHomeAndDeterministicPresetsToOtherBots() {
        assertEquals("01-cloud", BotAvatarPresets.defaultPresetId("Sora", isHome = true))
        val first = BotAvatarPresets.defaultPresetId("Frontend Architect", isHome = false)
        val second = BotAvatarPresets.defaultPresetId("Frontend Architect", isHome = false)
        assertEquals(first, second)
        assertTrue(BotAvatarPresets.ALL.any { it.id == first })
        assertNull(BotAvatarPresets.detectPresetId("data:image/png;base64,not-a-preset"))
        assertNull(BotAvatarPresets.detectPresetId(null))
    }
}
