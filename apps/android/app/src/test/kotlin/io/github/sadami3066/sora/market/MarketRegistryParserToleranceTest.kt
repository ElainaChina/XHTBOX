package io.github.sadami3066.sora.market

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 前向兼容：registry 里出现本版本不认识的条目类型时，只跳过该条目，
 * 不能让整份 registry 解析失败（否则旧客户端的市场会整体退回种子）。
 */
class MarketRegistryParserToleranceTest {

    @Test
    fun unknownEntryTypeIsSkipped() {
        val sha = "a".repeat(64)
        val payload = """
            {
              "schemaVersion": 3,
              "generatedAt": "2026-12-11T00:00:00Z",
              "keyId": "test-key",
              "entries": [
                {"type": "sticker", "id": "sticker.alpha", "name": "贴纸包"},
                {"type": "skill", "id": "skill.alpha", "name": "技能",
                 "artifact": {"url": "https://example.com/skill.zip", "sha256": "$sha", "size": 1024}}
              ]
            }
        """.trimIndent()

        val registry = MarketRegistryParser.parse(payload.toByteArray())

        assertEquals(1, registry.entries.size)
        assertEquals("skill.alpha", registry.entries.single().id)
        assertEquals(MarketEntryType.Skill, registry.entries.single().type)
    }
}