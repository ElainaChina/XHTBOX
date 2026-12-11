package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiFiltersTest {

    @Test
    fun thinkFilterSplitsReasoningFromContentAcrossChunks() {
        val filter = ThinkFilter()
        assertEquals("", filter.push("<thi"))
        assertEquals("", filter.push("nk>先想一下"))
        assertEquals("", filter.push("</thi"))
        assertEquals("答案", filter.push("nk>答案"))
        assertEquals("先想一下", filter.thinking.toString())
    }

    @Test
    fun thinkFilterKeepsUnclosedReasoningOutOfContent() {
        val filter = ThinkFilter()
        assertEquals("前", filter.push("前<think>只想"))
        assertEquals("", filter.flush())
        assertTrue(filter.thinking.toString().contains("只想"))
    }

    @Test
    fun stopFilterTruncatesAcrossChunksAndStops() {
        val filter = StopSequenceFilter(listOf("<|im_end|>"))
        assertEquals("你好", filter.push("你好<|im"))
        assertFalse(filter.stopped)
        assertEquals("", filter.push("_end|>再见"))
        assertTrue(filter.stopped)
        assertEquals("", filter.push("后面的内容"))
    }

    @Test
    fun stopFilterTruncatesAtFirstHit() {
        val filter = StopSequenceFilter(listOf("STOP"))
        assertEquals("hello ", filter.push("hello STOP world"))
        assertTrue(filter.stopped)
    }

    @Test
    fun stopFilterPassesThroughWhenNoStopsConfigured() {
        val filter = StopSequenceFilter(emptyList())
        assertEquals("随便输出", filter.push("随便输出"))
        assertFalse(filter.stopped)
    }
}
