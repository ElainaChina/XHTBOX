package io.github.sadami3066.sora.runtime.persona

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaStatePromptTest {

    @Test
    fun returnsNullWhenNothingToInject() {
        assertNull(PersonaStatePrompt.section(null, emptyList()))
        assertNull(PersonaStatePrompt.section("   ", listOf(" ", "")))
    }

    @Test
    fun rendersMoodAndPreferencesAsWrappedSection() {
        val section = PersonaStatePrompt.section("平静", listOf("喜欢简短回复", "不喜欢被催促"))
        assertTrue(section != null)
        assertTrue(section!!.startsWith("<${PersonaStatePrompt.SECTION_NAME}>"))
        assertTrue(section.contains("当前心情：平静"))
        assertTrue(section.contains("- 喜欢简短回复"))
        assertTrue(section.contains("- 不喜欢被催促"))
    }

    /** 注入内容是用户可编辑文本：XML 语法必须转义，避免破坏系统提示结构。 */
    @Test
    fun escapesXmlInMoodAndPreferences() {
        val section = PersonaStatePrompt.section("<b>开心</b>", listOf("a & b"))
        assertTrue(section != null)
        assertFalse(section!!.contains("<b>"))
        assertTrue(section.contains("&lt;b&gt;开心&lt;/b&gt;"))
        assertTrue(section.contains("a &amp; b"))
    }

    @Test
    fun clampsOversizedInput() {
        val mood = "m".repeat(PersonaStatePrompt.MAX_MOOD_CHARS + 50)
        val preferences = (1..PersonaStatePrompt.MAX_PREFERENCES + 5).map { "p$it" }
        val section = PersonaStatePrompt.section(mood, preferences)!!
        assertEquals(1, Regex("m+").findAll(section).count { it.value.length == PersonaStatePrompt.MAX_MOOD_CHARS })
        assertTrue(section.contains("p${PersonaStatePrompt.MAX_PREFERENCES}"))
        assertFalse(section.contains("p${PersonaStatePrompt.MAX_PREFERENCES + 1}"))
    }
}
