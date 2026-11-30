package io.github.sadami3066.sora.plugin.wecom

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WecomCliTest {
    @Test
    fun parsesVersionFromCliBanner() {
        assertEquals("1.3.4", WecomCli.parseVersion("wecom-cli 1.3.4"))
        assertEquals("1.3.4", WecomCli.parseVersion("\u001B[32mwecom-cli 1.3.4\u001B[0m\r\n"))
        assertEquals("1.3.4", WecomCli.parseVersion("wecom-cli\n1.3.4"))
        assertNull(WecomCli.parseVersion("command not found"))
    }

    @Test
    fun parsesAuthStatusRegardlessOfPrefixAndCase() {
        assertEquals(true, WecomCli.parseAuthStatus("Status: authorized"))
        assertEquals(false, WecomCli.parseAuthStatus("Status: Unauthorized"))
        assertEquals(true, WecomCli.parseAuthStatus("authorized"))
        assertEquals(false, WecomCli.parseAuthStatus("authorized: no\nStatus: unauthorized"))
        assertNull(WecomCli.parseAuthStatus("Status: pending"))
        assertNull(WecomCli.parseAuthStatus(""))
    }

    @Test
    fun parsesBotIdAndQrPageUrlFromNoisyOutput() {
        assertEquals("bot-abc", WecomCli.parseBotId("Bot ID: bot-abc\n"))
        assertNull(WecomCli.parseBotId("no bot here"))

        val url = WecomCli.parseQrPageUrl(
            "\u001B[36mQR code generated:\u001B[0m https://work.weixin.qq.com/ai/qc/gen?key=abc123.",
        )
        assertEquals("https://work.weixin.qq.com/ai/qc/gen?key=abc123", url)
        assertNull(WecomCli.parseQrPageUrl("no url"))
    }

    @Test
    fun completeQrCodeRequiresPngHeaderAndTrailer() {
        val file = File.createTempFile("wecom-qr", ".png")
        try {
            val header = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            val trailer = byteArrayOf(
                0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte(),
            )
            file.writeBytes(header + ByteArray(8) { it.toByte() } + trailer)
            assertTrue(WecomCli.isCompleteQrCode(file))

            file.writeBytes(header + ByteArray(8) { it.toByte() })
            assertFalse(WecomCli.isCompleteQrCode(file))

            file.writeBytes(ByteArray(16))
            assertFalse(WecomCli.isCompleteQrCode(file))
        } finally {
            file.delete()
        }
        assertFalse(WecomCli.isCompleteQrCode(file))
    }

    @Test
    fun archiveNamesFollowPublishedPackageLayout() {
        assertEquals("cli-linux-arm64-1.3.4.tgz", WecomCli.archiveName("1.3.4"))
        assertEquals(WecomCli.ARCHIVE_NAME, WecomCli.archiveName(WecomCli.VERSION))
        assertTrue(WecomCli.DOWNLOAD_URLS.first().startsWith("https://registry.npmjs.org/"))
        assertTrue(WecomCli.DOWNLOAD_URLS.last().startsWith("https://registry.npmmirror.com/"))
    }
}
