package io.github.sadami3066.sora.floating

import io.github.sadami3066.sora.ui.common.chat.PresentedItemType
import io.github.sadami3066.sora.ui.common.chat.parsePresentedItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FloatingDeliveryTest {
    @Test
    fun parsesDeliveredItemsWithTitleAndMime() {
        val raw = """
            {"items":[{"type":"file","path":"/tmp/report.md","name":"report.md","mime":"text/markdown","title":"季度报告"}]}
        """.trimIndent()
        val items = parsePresentedItems(raw) ?: error("expected parsed items")
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(PresentedItemType.FILE, item.type)
        assertEquals("report.md", item.name)
        assertEquals("/tmp/report.md", item.path)
        assertEquals("季度报告", item.title)
        assertEquals("text/markdown", item.mime)
    }

    @Test
    fun parsesImageAndCardItems() {
        val raw = """
            {"items":[
              {"type":"image","path":"/tmp/cover.png"},
              {"type":"card","id":"call-9","name":"订单卡片"}
            ]}
        """.trimIndent()
        val items = parsePresentedItems(raw) ?: error("expected parsed items")
        assertEquals(2, items.size)
        assertEquals(PresentedItemType.IMAGE, items[0].type)
        assertEquals(PresentedItemType.CARD, items[1].type)
        assertEquals("call-9", items[1].id)
        assertEquals("订单卡片", items[1].name)
    }

    @Test
    fun malformedPayloadIsRejected() {
        assertNull(parsePresentedItems("not json"))
        assertNull(parsePresentedItems("""{"items":[]}"""))
        assertNull(parsePresentedItems("""{"items":[{"type":"unknown","path":"/tmp/a"}]}"""))
        assertNull(parsePresentedItems("""{"items":[{"type":"file"}]}"""))
    }
}
