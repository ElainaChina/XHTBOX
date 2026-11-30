package io.github.sadami3066.sora.plugin.micloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiCloudPromptTest {
    private val en: MiCloudText = { _, english -> english }
    private val cjk = Regex("[\\u4e00-\\u9fff]")

    @Test
    fun englishPromptForSignedInUser() {
        val view = MiCloudSessionView(MiCloudSessionState.VERIFIED, "milous", 1L)
        val text = miCloudPromptBody(view, allCapabilities(), en)

        assertFalse(text, text.contains(cjk))
        assertTrue(text, text.contains("Signed in to Xiaomi Cloud (milous)"))
        assertTrue(text, text.contains("Enabled: "))
        assertTrue(text, text.contains("notes read"))
    }

    @Test
    fun englishPromptForMissingNicknameAndNoFeatures() {
        val view = MiCloudSessionView(MiCloudSessionState.VERIFIED, null, 1L)
        val text = miCloudPromptBody(view, MiCloudCapabilities(), en)

        assertFalse(text, text.contains(cjk))
        assertTrue(text, text.contains("Signed in to Xiaomi Cloud."))
        assertTrue(text, text.contains("All Xiaomi Cloud features are off"))
    }

    @Test
    fun englishPromptLocalizesExpiredAndSignedOutStates() {
        val expired = miCloudPromptBody(
            MiCloudSessionView(MiCloudSessionState.EXPIRED, "milous", 1L),
            MiCloudCapabilities(notesRead = true),
            en,
        )
        assertFalse(expired, expired.contains(cjk))
        assertTrue(expired, expired.contains("expired"))

        val signedOut = miCloudPromptBody(
            MiCloudSessionView(MiCloudSessionState.SIGNED_OUT, null, null),
            allCapabilities(),
            en,
        )
        assertFalse(signedOut, signedOut.contains(cjk))
        assertTrue(signedOut, signedOut.contains("Not signed in"))

        val unknown = miCloudPromptBody(null, allCapabilities(), en)
        assertFalse(unknown, unknown.contains(cjk))
        assertTrue(unknown, unknown.contains("unknown"))
    }

    @Test
    fun chinesePromptListsEnabledFeatures() {
        val view = MiCloudSessionView(MiCloudSessionState.VERIFIED, "小明", 1L)
        val text = miCloudPromptBody(view, allCapabilities(), chineseText)

        assertTrue(text, text.contains("小米云插件已登录（小明）"))
        assertTrue(text, text.contains("已开启："))
        assertTrue(text, text.contains("账号与空间"))
        assertTrue(text, text.contains("、"))
    }

    @Test
    fun enabledFeatureLabelsFollowCapabilities() {
        val capabilities = MiCloudCapabilities(notesRead = true, smsRead = true, accountRead = true)

        assertEquals(
            listOf("账号与空间", "笔记读取", "短信读取"),
            enabledFeatureLabels(capabilities, chineseText),
        )
        assertEquals(
            listOf("account and storage", "notes read", "SMS read"),
            enabledFeatureLabels(capabilities, en),
        )
        assertTrue(enabledFeatureLabels(MiCloudCapabilities(), en).isEmpty())
    }
}
