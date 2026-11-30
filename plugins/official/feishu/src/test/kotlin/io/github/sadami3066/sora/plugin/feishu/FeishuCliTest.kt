package io.github.sadami3066.sora.plugin.feishu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeishuCliTest {
    @Test
    fun parsesAuthStatusFromRealCliFixture() {
        val status = FeishuCli.parseAuthStatus(loadFixture("auth-status.json"))
        assertEquals("cli_aa69cbaf67b8dc11", status?.appId)
        assertEquals(true, status?.appConfigured)
        assertEquals(true, status?.userReady)
        assertEquals("黄宇鹏", status?.account)
        assertEquals(5, status?.scopeCount)
        assertEquals("User identity: ready", status?.message)
    }

    @Test
    fun parsesAuthStatusEvenWithNoiseBeforeJson() {
        val status = FeishuCli.parseAuthStatus(
            "\u001B[32mchecking\u001B[0m\n" + loadFixture("auth-status.json") + "\ntrailing note",
        )
        assertEquals("cli_aa69cbaf67b8dc11", status?.appId)
        assertEquals(true, status?.userReady)
    }

    @Test
    fun unavailableUserIsReportedAsNotReady() {
        val status = FeishuCli.parseAuthStatus(
            """{"appId":"cli_x","identities":{"user":{"available":false,"message":"not logged in"}}}""",
        )
        assertEquals(true, status?.appConfigured)
        assertEquals(false, status?.userReady)
        assertNull(status?.account)
        assertEquals(0, status?.scopeCount)
        assertEquals("not logged in", status?.message)
        assertNull(FeishuCli.parseAuthStatus("no json here"))
    }

    @Test
    fun parsesVersionFromCliBanner() {
        assertEquals("1.0.100", FeishuCli.parseVersion("lark-cli version 1.0.100"))
        assertEquals("1.0.100", FeishuCli.parseVersion("some preamble\n1.0.100\n"))
        assertNull(FeishuCli.parseVersion("command not found"))
    }

    @Test
    fun parsesDeviceCodeChallenge() {
        val challenge = FeishuCli.parseLoginChallenge(
            """
            authorizing device…
            {"verification_url":"https://open.feishu.cn/page/cli?user_code=ABCD-EFGH","device_code":"device-123"}
            """.trimIndent(),
        )
        assertEquals("https://open.feishu.cn/page/cli?user_code=ABCD-EFGH", challenge?.verificationUrl)
        assertEquals("device-123", challenge?.deviceCode)
        assertNull(FeishuCli.parseLoginChallenge("""{"verification_url":"https://x"}"""))
        assertNull(FeishuCli.parseLoginChallenge("no json"))
    }

    @Test
    fun parsesLoginResultAndMissingScopes() {
        val result = FeishuCli.parseLoginResult(
            """{"event":"authorization_complete","user_name":"milous","granted":["a","b"],"missing":["im:chat:write"],"warning":{"hint":"grant later"}}""",
        )
        assertEquals("milous", result?.account)
        assertEquals(2, result?.grantedCount)
        assertEquals(listOf("im:chat:write"), result?.missingScopes)
        assertEquals("grant later", result?.warning)

        val scopeOnly = FeishuCli.parseLoginResult(
            """{"user_name":"milous","scope":"im:chat:read calendar:calendar:read"}""",
        )
        assertEquals(2, scopeOnly?.grantedCount)

        assertNull(FeishuCli.parseLoginResult("""{"event":"authorization_pending"}"""))
        assertNull(FeishuCli.parseLoginResult("""{"event":"authorization_complete"}""")?.account)
        assertNull(FeishuCli.parseLoginResult("not json"))
    }

    @Test
    fun configInitPrefersCliAuthorizeUrl() {
        val output = """
            open this overview page: https://open.feishu.cn/app
            then continue at https://open.feishu.cn/page/cli?app_id=cli_x&state=42
            it may expire
        """.trimIndent()
        assertEquals(
            "https://open.feishu.cn/page/cli?app_id=cli_x&state=42",
            FeishuCli.parseConfigInitUrl(output),
        )
        assertEquals("https://open.feishu.cn/app", FeishuCli.parseConfigInitUrl("only https://open.feishu.cn/app here"))
        assertNull(FeishuCli.parseConfigInitUrl("no links"))
    }
}
