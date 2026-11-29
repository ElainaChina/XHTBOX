package io.github.sadami3066.sora.ui.common.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredUserContentParserTest {
    @Test
    fun parsesBrowserCommentsXmlAndFollowUpText() {
        val raw = """
            <browser_comments url="https://example.com/docs" title="Docs — Sora">
              <item selector="main > h1" snippet="Welcome">Fix spacing here</item>
              <item selector="footer" snippet="Links">Align right</item>
            </browser_comments>
            Please apply both edits.
        """.trimIndent()

        val parsed = parseStructuredUserContent(raw)
        assertEquals(1, parsed.blocks.size)
        val block = parsed.blocks.single() as StructuredUserBlock.BrowserComments
        assertEquals("Docs — Sora", block.pageTitle)
        assertEquals("example.com", block.pageHost)
        assertEquals(2, block.items.size)
        assertEquals("Fix spacing here", block.items[0].comment)
        assertEquals("Please apply both edits.", parsed.plainText)
    }

    @Test
    fun parsesGoalRoundReminderAndJobBlocks() {
        val goal = parseStructuredUserContent(
            """<goal_round round="2" max="5" objective="Audit all tests">Check failures</goal_round>""",
        )
        val goalBlock = goal.blocks.single() as StructuredUserBlock.GoalRound
        assertEquals(2, goalBlock.round)
        assertEquals(5, goalBlock.maxRounds)
        assertEquals("Audit all tests", goalBlock.objective)

        val reminder = parseStructuredUserContent("[Reminder: Standup] Join the team sync")
        val remBlock = reminder.blocks.single() as StructuredUserBlock.Reminder
        assertEquals("Standup", remBlock.title)
        assertEquals("Join the team sync", remBlock.body)

        val job = parseStructuredUserContent("[Background task build] Completed cleanly")
        val jobBlock = job.blocks.single() as StructuredUserBlock.JobWakeup
        assertEquals("build", jobBlock.label)
        assertEquals("Completed cleanly", jobBlock.summary)

        val plain = parseStructuredUserContent("Hello Sora!")
        assertTrue(plain.blocks.isEmpty())
        assertEquals("Hello Sora!", plain.plainText)
    }
}
