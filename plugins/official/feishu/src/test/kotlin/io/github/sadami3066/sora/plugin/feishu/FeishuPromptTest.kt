package io.github.sadami3066.sora.plugin.feishu

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeishuPromptTest {
    private val zh: (String, String) -> String = { chinese, _ -> chinese }
    private val en: (String, String) -> String = { _, english -> english }
    private val cjk = Regex("[\\u4e00-\\u9fff]")

    @Test
    fun connectedPromptUsesUserLanguage() {
        val snapshot = FeishuSnapshot(
            installedVersion = "1.0.100",
            appConfigured = true,
            connected = true,
            account = "milous",
        )
        val chinese = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = zh)
        val english = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = en)

        assertTrue(chinese, chinese.contains("已连接"))
        assertTrue(chinese, chinese.contains("milous"))
        assertTrue(chinese, chinese.contains("sora-feishu"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("connected"))
        assertTrue(english, english.contains("sora-feishu"))
    }

    @Test
    fun connectedPromptWithoutAccountNameFallsBackToCurrentAccount() {
        val snapshot = FeishuSnapshot(installedVersion = "1.0.100", connected = true)
        val chinese = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = zh)
        val english = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = en)

        assertTrue(chinese, chinese.contains("当前账号"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("the current account"))
    }

    @Test
    fun installedButNotConnectedPromptAsksToSignIn() {
        val snapshot = FeishuSnapshot(installedVersion = "1.0.100", appConfigured = true, connected = false)
        val chinese = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = zh)
        val english = feishuPromptBody(linuxAvailable = true, snapshot = snapshot, text = en)

        assertTrue(chinese, chinese.contains("1.0.100"))
        assertTrue(chinese, chinese.contains("尚未连接"))
        assertFalse(english, english.contains(cjk))
        assertTrue(english, english.contains("not connected"))
    }

    @Test
    fun missingComponentAndMissingRuntimeStayBilingual() {
        val notInstalled = FeishuSnapshot(installedVersion = null)
        assertFalse(feishuPromptBody(true, notInstalled, en), feishuPromptBody(true, notInstalled, en).contains(cjk))
        assertTrue(feishuPromptBody(true, notInstalled, en), feishuPromptBody(true, notInstalled, en).contains("install"))

        val noRuntime = feishuPromptBody(linuxAvailable = false, snapshot = notInstalled, text = en)
        assertFalse(noRuntime, noRuntime.contains(cjk))
        assertTrue(noRuntime, noRuntime.contains("arm64"))

        val loading = feishuPromptBody(linuxAvailable = true, snapshot = null, text = en)
        assertFalse(loading, loading.contains(cjk))
        assertTrue(loading, loading.contains("loading"))
    }
}
