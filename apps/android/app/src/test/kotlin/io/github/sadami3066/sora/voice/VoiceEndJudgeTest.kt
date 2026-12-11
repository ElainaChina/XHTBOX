package io.github.sadami3066.sora.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceEndJudgeTest {

    @Test
    fun parsesVerdictsAndFallsBackToEnd() {
        assertEquals(VoiceEndJudge.Verdict.WAIT, VoiceEndJudge.parse("WAIT"))
        assertEquals(VoiceEndJudge.Verdict.WAIT, VoiceEndJudge.parse("结论：wait。"))
        assertEquals(VoiceEndJudge.Verdict.END, VoiceEndJudge.parse("END"))
        assertEquals(VoiceEndJudge.Verdict.END, VoiceEndJudge.parse("END, 因为句子完整"))
        assertEquals(VoiceEndJudge.Verdict.UNKNOWN, VoiceEndJudge.parse("不知道"))
        assertEquals(VoiceEndJudge.Verdict.UNKNOWN, VoiceEndJudge.parse(null))
        assertFalse(VoiceEndJudge.Verdict.UNKNOWN.shouldExtend)
    }

    @Test
    fun waitIsClampedByTotalBudget() {
        assertEquals(VoiceEndJudge.WAIT_EXTEND_MS, VoiceEndJudge.waitMillis(VoiceEndJudge.Verdict.WAIT, 0))
        assertEquals(2_000L, VoiceEndJudge.waitMillis(VoiceEndJudge.Verdict.WAIT, 8_000))
        assertNull(VoiceEndJudge.waitMillis(VoiceEndJudge.Verdict.WAIT, 10_000))
        assertNull(VoiceEndJudge.waitMillis(VoiceEndJudge.Verdict.END, 0))
    }

    @Test
    fun wakeWordMatchingIgnoresSpacingAndPunctuation() {
        assertTrue(VoiceEndJudge.matches("嘿，小 海！在吗", "嘿小海"))
        assertTrue(VoiceEndJudge.matches("Hello XiaoHai", "xiaohai"))
        assertFalse(VoiceEndJudge.matches("今天天气不错", "嘿小海"))
        assertFalse(VoiceEndJudge.matches("随便说点什么", ""))
    }
}