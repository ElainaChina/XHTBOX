package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 本地模型「卡在思考」修复：思考开关判定、未闭合思考的兜底输出、速度档位。 */
class LocalModelThinkingPolicyTest {

    private fun user(text: String) = LocalChatMessage(role = "user", content = text)
    private fun system(text: String) = LocalChatMessage(role = "system", content = text)

    @Test
    fun explicitNoThinkWins() {
        assertEquals(false, explicitThinkingSwitch(listOf(user("简单说说 /no_think"))))
    }

    @Test
    fun explicitThinkWins() {
        assertEquals(true, explicitThinkingSwitch(listOf(user("请详细推理 /think"))))
    }

    @Test
    fun plainTextHasNoExplicitSwitch() {
        assertEquals(null, explicitThinkingSwitch(listOf(system("你是助手"), user("你好"))))
    }

    @Test
    fun reasoningEffortMapsToThinking() {
        assertEquals(false, reasoningEffortAllowsThinking("none"))
        assertEquals(false, reasoningEffortAllowsThinking("off"))
        assertEquals(false, reasoningEffortAllowsThinking("minimal"))
        assertEquals(true, reasoningEffortAllowsThinking("medium"))
        assertEquals(true, reasoningEffortAllowsThinking("HIGH"))
        assertEquals(null, reasoningEffortAllowsThinking(null))
        assertEquals(null, reasoningEffortAllowsThinking("   "))
    }

    @Test
    fun thinkingOffByDefault() {
        // 默认值决定「不点思考时」的行为：关闭，避免小模型把预算全花在推理上。
        assertEquals(false, LocalChatPrefs.thinking.value)
    }

    @Test
    fun unclosedThinkingStillYieldsText() {
        val filter = OpenAiCompatServer.ThinkFilter()
        assertEquals("你好", filter.push("你好"))
        // 进入思考区后正文不可见，但内容要留在缓冲里，供截断时兜底输出
        assertEquals("", filter.push(" thinking"))
        assertEquals("", filter.push("先想一想"))
        val tail = filter.flush()
        assertTrue(tail.isNotEmpty())
        assertTrue(tail.contains("先想一想"))
    }

    @Test
    fun speedTiersScaleThreads() {
        assertEquals(2, LocalSpeed.SAVING.threads(8))
        assertEquals(3, LocalSpeed.BALANCED.threads(8))
        assertEquals(4, LocalSpeed.FAST.threads(8))
        // 小核设备不会因为档位高就超配
        assertEquals(2, LocalSpeed.FAST.threads(2))
    }

    @Test
    fun speedTierCyclesAndFallsBackToFast() {
        assertEquals(LocalSpeed.BALANCED, LocalSpeed.SAVING.next())
        assertEquals(LocalSpeed.FAST, LocalSpeed.BALANCED.next())
        assertEquals(LocalSpeed.SAVING, LocalSpeed.FAST.next())
        assertEquals(LocalSpeed.FAST, LocalSpeed.of(99))
    }
}