package io.github.sadami3066.sora.runtime.character

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterCardTest {

    @Test
    fun parsesV3AndKeepsUnknownFields() {
        val text = """
            {
              "spec": "chara_card_v3",
              "spec_version": "3.0",
              "data": {
                "name": "小海",
                "description": "一只爱看海的海兔",
                "personality": "慢热",
                "first_mes": "你来啦",
                "x_custom": {"keep": true},
                "tags": ["治愈"]
              }
            }
        """.trimIndent()
        val parsed = CharacterCardCodec.parse(text)
        assertTrue(parsed is CharacterCardParseResult.Success)
        val card = (parsed as CharacterCardParseResult.Success).card
        assertEquals("小海", card.data.name)
        assertEquals(listOf("治愈"), card.data.tags)

        val encoded = CharacterCardCodec.encode(card)
        assertTrue(encoded.contains("x_custom"))
        assertTrue(encoded.contains("\"keep\""))
    }

    @Test
    fun parsesFlatV1CardWithWarning() {
        val parsed = CharacterCardCodec.parse("""{"name":"旧卡","description":"平铺格式"}""")
        val success = parsed as CharacterCardParseResult.Success
        assertEquals("chara_card_v1", success.card.spec)
        assertTrue(success.warnings.any { it.contains("v1") })
    }

    @Test
    fun rejectsCardWithoutName() {
        val parsed = CharacterCardCodec.parse("""{"spec":"chara_card_v3","data":{"description":"无名"}}""")
        assertTrue(parsed is CharacterCardParseResult.Failure)
    }

    @Test
    fun mapperKeepsUserTextOutsideMarkers() {
        val card = CharacterCardCodec.parse(
            """
                {"spec":"chara_card_v3","data":{
                  "name":"小海","description":"爱看海","personality":"慢热",
                  "first_mes":"你来啦","alternate_greetings":["早","晚安"]}}
            """.trimIndent(),
        ).let { (it as CharacterCardParseResult.Success).card }

        val merge = CharacterCardMapper.applyToDoc("我自己的补充：叫我老板。\n", card)
        assertTrue(merge.doc.contains("叫我老板"))
        assertTrue(merge.doc.contains(CharacterCardMapper.BEGIN))

        val data = CharacterCardMapper.extractFromDoc(merge.doc)
        assertNotNull(data)
        assertEquals("小海", data!!.name)
        assertEquals("爱看海", data.description)
        assertEquals(listOf("早", "晚安"), data.alternateGreetings)
    }

    @Test
    fun mapperReplacesPreviousBlockOnReimport() {
        val first = CharacterCardCodec.parse("""{"spec":"chara_card_v3","data":{"name":"A","description":"旧"}}""")
            .let { (it as CharacterCardParseResult.Success).card }
        val second = CharacterCardCodec.parse("""{"spec":"chara_card_v3","data":{"name":"A","description":"新"}}""")
            .let { (it as CharacterCardParseResult.Success).card }
        val once = CharacterCardMapper.applyToDoc("保留这一段\n", first).doc
        val twice = CharacterCardMapper.applyToDoc(once, second).doc
        assertEquals(1, Regex(Regex.escape(CharacterCardMapper.BEGIN)).findAll(twice).count())
        assertTrue(twice.contains("新"))
        assertFalse(twice.contains("旧"))
        assertTrue(twice.contains("保留这一段"))
    }

    @Test
    fun mapperDropsLowValueSectionsWhenOverBudget() {
        val card = CharacterCardV3(
            data = CharacterCardData(
                name = "小海",
                description = "d".repeat(400),
                personality = "p".repeat(200),
                scenario = "s".repeat(200),
                mesExample = "m".repeat(400),
                tags = listOf("t1", "t2"),
            ),
        )
        val result = CharacterCardMapper.applyToDoc(null, card, maxBytes = 600)
        assertTrue(result.warnings.isNotEmpty())
        val extracted = CharacterCardMapper.extractFromDoc(result.doc)
        assertNotNull(extracted)
        assertEquals("小海", extracted!!.name)
    }

    @Test
    fun pngRoundTripKeepsCardInTextChunk() {
        val png = minimalPng()
        val card = CharacterCardCodec.parse(
            """{"spec":"chara_card_v3","data":{"name":"小海","description":"带图卡"}}""",
        ).let { (it as CharacterCardParseResult.Success).card }

        val withCard = CharacterCardPng.embedCard(png, card)
        assertTrue(CharacterCardPng.isPng(withCard))
        assertTrue(CharacterCardPng.readTextChunks(withCard).containsKey(CharacterCardPng.KEY_CCV3))

        val extracted = CharacterCardPng.extractCard(withCard)
        assertTrue(extracted is CharacterCardParseResult.Success)
        assertEquals("小海", (extracted as CharacterCardParseResult.Success).card.data.name)
        assertFalse(CharacterCardPng.isApng(withCard))
    }

    @Test
    fun pngWithoutCardReturnsNull() {
        assertEquals(null, CharacterCardPng.extractCard(minimalPng()))
    }

    private fun minimalPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteArray(13)
        ihdr[3] = 1
        ihdr[7] = 1
        ihdr[8] = 8
        ihdr[9] = 0
        out.write(chunk("IHDR", ihdr))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream()
        out.write(intBytes(data.size))
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        out.write(intBytes(crc.value.toInt()))
        return out.toByteArray()
    }

    private fun intBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )
}