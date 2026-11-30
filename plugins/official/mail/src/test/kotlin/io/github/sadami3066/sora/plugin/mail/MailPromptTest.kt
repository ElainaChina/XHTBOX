package io.github.sadami3066.sora.plugin.mail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailPromptTest {
    private val account = MailAccount(
        id = "account-1",
        providerId = "custom",
        email = "user@example.com",
        displayName = "User",
        color = 0,
        createdAt = 1L,
    )

    private val zh: (String, String) -> String = { chinese, _ -> chinese }
    private val en: (String, String) -> String = { _, english -> english }
    private val cjk = Regex("[\\u4e00-\\u9fff]")

    @Test
    fun promptDescribesRulesAndPresentInstruction() {
        val text = mailPromptBody(
            MailState(accounts = listOf(account), unreadByAccount = mapOf("account-1" to 3)),
            zh,
        )
        assertTrue(text, text.contains("user@example.com"))
        assertTrue(text, text.contains("未读 3"))
        assertTrue(text, text.contains("mail_save_attachment"))
        assertTrue(text, text.contains("正文只写结论与下一步"))
        assertFalse(text, text.contains("不要再抄"))
    }

    @Test
    fun promptMentionsMissingAccountAndPresentInstruction() {
        val text = mailPromptBody(MailState(), zh)
        assertTrue(text, text.contains("没有已连接的邮箱账号"))
        assertTrue(text, text.contains("正文只写结论与下一步"))
        assertFalse(text, text.contains("不要再抄"))
    }

    @Test
    fun englishPromptStaysEnglishWithConnectedAccount() {
        val text = mailPromptBody(
            MailState(accounts = listOf(account), unreadByAccount = mapOf("account-1" to 3)),
            en,
        )
        assertFalse(text, text.contains(cjk))
        assertTrue(text, text.contains("user@example.com"))
        assertTrue(text, text.contains("3 unread"))
        assertTrue(text, text.contains("mail_save_attachment"))
        assertTrue(text, text.contains("untrusted"))
    }

    @Test
    fun englishPromptStaysEnglishWithoutAccount() {
        val text = mailPromptBody(MailState(), en)
        assertFalse(text, text.contains(cjk))
        assertTrue(text, text.contains("No mailbox is connected"))
    }

    @Test
    fun promptListsEveryAccountWithItsUnreadCount() {
        val second = account.copy(id = "account-2", email = "other@example.com")
        val text = mailPromptBody(
            MailState(
                accounts = listOf(account, second),
                unreadByAccount = mapOf("account-1" to 3, "account-2" to 0),
            ),
            zh,
        )
        assertTrue(text, text.contains("user@example.com（未读 3）"))
        assertTrue(text, text.contains("other@example.com（未读 0）"))
    }
}
