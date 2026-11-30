package io.github.sadami3066.sora.plugin.wecom

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WecomPromptTest {
    private val zh: (String, String) -> String = { chinese, _ -> chinese }
    private val en: (String, String) -> String = { _, english -> english }
    private val cjk = Regex("[\\u4e00-\\u9fff]")

    @Test
    fun connectedPromptUsesUserLanguageAndKeepsCommandDiscipline() {
        val status = WecomStatus(cliVersion = "1.3.4", authorized = true, botId = "bot-123")
        val chinese = wecomPromptBody(status, zh)
        val english = wecomPromptBody(status, en)

        assertTrue(chinese, chinese.contains("已连接"))
        assertTrue(chinese, chinese.contains("Bot ID：bot-123"))
        assertTrue(chinese, chinese.contains("--dry-run"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("connected"))
        assertTrue(english, english.contains("Bot ID: bot-123"))
        assertTrue(english, english.contains("--dry-run"))
    }

    @Test
    fun connectedPromptOmitsBotIdWhenUnknown() {
        val status = WecomStatus(cliVersion = "1.3.4", authorized = true, botId = null)

        assertFalse(wecomPromptBody(status, zh), wecomPromptBody(status, zh).contains("Bot ID"))
        assertFalse(wecomPromptBody(status, en), wecomPromptBody(status, en).contains("Bot ID"))
    }

    @Test
    fun installedButUnauthorizedPromptAsksForScanAuthorization() {
        val status = WecomStatus(cliVersion = "1.3.4", authorized = false)
        val chinese = wecomPromptBody(status, zh)
        val english = wecomPromptBody(status, en)

        assertTrue(chinese, chinese.contains("尚未连接"))
        assertTrue(chinese, chinese.contains("扫码"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("scan"))
    }

    @Test
    fun missingComponentPromptAsksForInstall() {
        val status = WecomStatus(cliVersion = null, authorized = false)
        val chinese = wecomPromptBody(status, zh)
        val english = wecomPromptBody(status, en)

        assertTrue(chinese, chinese.contains("尚未安装"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("install"))
    }
}
