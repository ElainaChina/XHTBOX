package io.github.sadami3066.sora.data.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

    @Test
    fun `authorization header is masked but keeps verb`() {
        val out = Redactor.redact("Authorization: Bearer abcdef1234567890")
        assertTrue(out.startsWith("Authorization: Bearer "))
        assertFalse(out.contains("abcdef1234567890"))
        assertTrue(out.contains("****"))
    }

    @Test
    fun `sk prefixed key is masked`() {
        val out = Redactor.redact("connect failed with key sk-proj-abcdef123456")
        assertFalse(out.contains("sk-proj-abcdef123456"))
        assertTrue(out.contains("****"))
    }

    @Test
    fun `github token is masked keeping prefix`() {
        val out = Redactor.redact("push to https://ghp_ABCDEFGHIJKLMNOPQRSTUVWXYZ123456@github.com/x")
        assertFalse(out.contains("ghp_ABCDEFGHIJKLMNOPQRSTUVWXYZ123456"))
        assertTrue(out.contains("ghp_****"))
    }

    @Test
    fun `phone number is masked`() {
        val out = Redactor.redact("用户手机号 13812345678 注册成功")
        assertFalse(out.contains("13812345678"))
        assertTrue(out.contains("1381****5678"))
    }

    @Test
    fun `email keeps first char and domain`() {
        val out = Redactor.redact("contact zhangsan@example.com for help")
        assertFalse(out.contains("zhangsan@example.com"))
        assertTrue(out.contains("z****@example.com"))
    }

    @Test
    fun `url sensitive query param is masked`() {
        val out = Redactor.redact("GET https://x.com/api?access_token=abcdef1234567890&limit=10")
        assertFalse(out.contains("abcdef1234567890"))
        assertTrue(out.contains("access_token=abcd****7890"))
        assertTrue(out.contains("limit=10"))
    }

    @Test
    fun `long hex secret is masked`() {
        val out = Redactor.redact("digest=deadbeefdeadbeefdeadbeefdeadbeef")
        assertFalse(out.contains("deadbeefdeadbeefdeadbeefdeadbeef"))
    }

    @Test
    fun `plain text stays untouched`() {
        val text = "模型加载失败：内存不足，请关闭其他应用"
        assertEquals(text, Redactor.redact(text))
    }

    @Test
    fun `throwable stack is redacted`() {
        val error = RuntimeException("bad key sk-abcdefghijklmnop1234")
        val out = Redactor.redactThrowable(error)
        assertTrue(out.contains("RuntimeException"))
        assertFalse(out.contains("sk-abcdefghijklmnop1234"))
    }
}
