package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地模型「卡在思考」修复：思考策略与未闭合思考的兜底输出。 */
class LocalModelThinkingPolicyTest {

    private fun user(text: String) = LocalChatMessage(role = "user", content = text)
    private fun system(text: String) = LocalChatMessage(role = "system", content = text)

    @Test
    fun qwen3UserTurnGetsNoThinkSuffix() {
        val messages = listOf(system("你是助手"), user("你好"))
        val result = applyThinkingPolicy(messages, "qwen3-0.6b-q4")
        assertEquals(2, result.size)
        assertEquals("你是助手", result[0].content)
        assertTrue(result[1].content.endsWith("/no_think"))
        assertTrue(result[1].content.startsWith("你好"))
    }

    @Test
    fun explicitThinkIsRespected() {
        val messages = listOf(user("请详细推理 /think"))
        val result = applyThinkingPolicy(messages, "qwen3-0.6b-q4")
        assertEquals("请详细推理 /think", result[0].content)
    }

    @Test
    fun otherFamiliesAreUntouched() {
        val messages = listOf(user("你好"))
        val result = applyThinkingPolicy(messages, "qwen2.5-0.5b-q4")
        assertEquals("你好", result[0].content)
    }

    @Test
    fun repeatedApplyIsIdempotent() {
        val once = applyThinkingPolicy(
            listOf(user("你好")),
            "qwen3-0.6b-q4",
        )
        val twice = applyThinkingPolicy(once, "qwen3-0.6b-q4")
        assertEquals(once[0].content, twice[0].content)
    }

    @Test
    fun unclosedThinkingStillYieldsText() {
        val filter = OpenAiCompatServer.ThinkFilter()
        assertEquals("你好", filter.push("你好"))
        // 进入思考区后正文不可见，但内容要留在缓冲里，供截断时兜底输出
        assertEquals("", filter.push("<think>"))
        assertEquals("", filter.push("先想一想"))
        val tail = filter.flush()
        assertTrue(tail.isNotEmpty())
        assertTrue(tail.contains("先想一想"))
    }
}