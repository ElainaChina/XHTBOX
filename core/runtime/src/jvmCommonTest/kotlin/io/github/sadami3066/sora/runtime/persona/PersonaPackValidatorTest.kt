package io.github.sadami3066.sora.runtime.persona

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaPackValidatorTest {

    /** 合法整包：schema 版本、必填字段、域白名单、条目白名单全部通过。 */
    @Test
    fun acceptsWellFormedPack() {
        val pack = PersonaPack(
            persona = PersonaIdentityPack(
                name = "小海兔",
                personality = "随身助手",
                boundaries = listOf("不聊工作"),
            ),
            config = PersonaConfigPack(
                defaultModel = PersonaModelSlot("deepseek", "chat", "OFF"),
                capabilities = PersonaCapabilitySlots(memoryScope = "PERSONAL"),
            ),
            fragments = listOf(
                PersonaFragment("f1", "FACT", "用户住在杭州", 1L, 2L),
            ),
            relationship = PersonaRelationshipPack(
                relations = listOf(PersonaRelation("妈妈", "我", "family_of")),
                ledger = listOf(PersonaLedgerEntry("f1", "FACT", "用户住在杭州", 1L, 2L)),
            ),
            state = PersonaStatePack(growthTraits = "越来越会安慰人", mood = "平静"),
            skills = listOf("karpathy"),
            assets = mapOf("assets/avatar.png" to byteArrayOf(1)),
            diaries = mapOf("diary/2025-10-01.md" to "# 2025-10-01\n\n- 08:00 · FACT · 用户住在杭州\n"),
        )
        val result = PersonaPackValidator.validateZip(PersonaPackCodec.packToBytes(pack))
        assertTrue(result.issues.toString(), result.ok)
    }

    /** M3 diary 白名单：`diary/YYYY-MM-DD.md` 放行，其他 diary 路径与空归档拒收。 */
    @Test
    fun validatesDiaryEntries() {
        val base = mapOf(
            PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString(),
        )
        val good = validate(
            base + ("diary/2025-10-01.md" to "# 2025-10-01\n\n- 08:00 · FACT · 用户住在杭州\n"),
        )
        assertTrue(good.issues.toString(), good.ok)

        val badName = validate(base + ("diary/notes/today.md" to "# x"))
        assertFalse(badName.ok)
        assertTrue(badName.issues.any { it.code == "entry_unknown" && it.location == "diary/notes/today.md" })

        val empty = validate(base + ("diary/2025-10-01.md" to ""))
        assertFalse(empty.ok)
        assertTrue(empty.issues.any { it.code == "field_required" && it.location == "diary/2025-10-01.md" })
    }

    @Test
    fun rejectsWrongSchemaVersion() {
        val personaJson = """{"schema":"persona/v2","identity":{"name":"小海兔"}}"""
        val result = validate(mapOf(PersonaPackFormat.ENTRY_PERSONA to personaJson))
        assertFalse(result.ok)
        assertEquals("schema_version", result.firstFailure?.code)
        assertEquals(PersonaPackFormat.ENTRY_PERSONA, result.firstFailure?.location)
    }

    @Test
    fun rejectsMissingPersonaEntry() {
        val result = validate(
            mapOf(
                PersonaPackFormat.ENTRY_FRAGMENTS to
                    PersonaFragmentsPack(emptyList()).toJson().toString(),
            ),
        )
        assertFalse(result.ok)
        assertTrue(result.issues.any { it.code == "entry_missing" && it.location == PersonaPackFormat.ENTRY_PERSONA })
    }

    /** 域白名单：非 PERSONAL 域（含工作/学习域）逐条拒收，FAIL 首错能定位到具体 fragment。 */
    @Test
    fun rejectsNonPersonalDomainFragments() {
        val fragments = PersonaFragmentsPack(
            listOf(
                PersonaFragment("f1", "FACT", "个人记忆", 1L, 2L),
                PersonaFragment("f2", "FACT", "项目排期", 1L, 2L, domain = "WORK"),
            ),
        ).toJson().toString()
        val result = validate(
            mapOf(
                PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString(),
                PersonaPackFormat.ENTRY_FRAGMENTS to fragments,
            ),
        )
        assertFalse(result.ok)
        val issue = result.issues.first { it.code == "domain_not_allowed" }
        assertEquals("memories/fragments.json#fragments[1].domain", issue.location)
    }

    @Test
    fun rejectsBlankRequiredFields() {
        val result = validate(
            mapOf(
                PersonaPackFormat.ENTRY_PERSONA to """{"schema":"persona/v1","identity":{"name":"  "}}""",
                PersonaPackFormat.ENTRY_FRAGMENTS to
                    """{"schema":"persona/v1","fragments":[{"id":"f1","kind":"","content":""}]}""",
            ),
        )
        assertFalse(result.ok)
        assertTrue(result.issues.any { it.code == "field_required" && it.location == "persona.json#identity.name" })
        assertTrue(result.issues.any { it.code == "field_required" && it.location == "memories/fragments.json#fragments[0].kind" })
        assertTrue(result.issues.any { it.code == "field_required" && it.location == "memories/fragments.json#fragments[0].content" })
    }

    @Test
    fun rejectsUnknownEntriesIncludingSecrets() {
        val result = validate(
            mapOf(
                PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString(),
                "secrets/keys.json" to """{"apiKey":"sk-xxx"}""",
                "chat/session1.jsonl" to "not-allowed",
            ),
        )
        assertFalse(result.ok)
        val locations = result.issues.filter { it.code == "entry_unknown" }.map { it.location }
        assertTrue(locations.contains("secrets/keys.json"))
        assertTrue(locations.contains("chat/session1.jsonl"))
    }

    /** zip 安全：路径穿越 / 绝对路径 / 反斜杠样本逐条上报，且不中断其余检查。 */
    @Test
    fun rejectsUnsafeZipEntryNames() {
        val zip = buildZip(
            mapOf(
                "../evil.json" to "{}",
                "/abs/path.json" to "{}",
                "a\\..\\b.json" to "{}",
                PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString(),
            ).mapValues { (_, content) -> content.toByteArray(Charsets.UTF_8) },
        )
        val result = PersonaPackValidator.validateZip(zip)
        assertFalse(result.ok)
        val locations = result.issues.filter { it.code == "entry_unsafe" }.map { it.location }.toSet()
        assertEquals(setOf("../evil.json", "/abs/path.json", "a\\..\\b.json"), locations)
    }

    @Test
    fun rejectsMalformedJson() {
        val result = validate(mapOf(PersonaPackFormat.ENTRY_PERSONA to "{ not json"))
        assertFalse(result.ok)
        assertEquals("json_invalid", result.firstFailure?.code)
        assertEquals(PersonaPackFormat.ENTRY_PERSONA, result.firstFailure?.location)
    }

    @Test
    fun rejectsNotAZip() {
        val result = PersonaPackValidator.validateZip("plain text".toByteArray())
        assertFalse(result.ok)
        assertEquals("zip_unreadable", result.firstFailure?.code)
    }

    @Test
    fun rejectsInvalidConfigAndDuplicateFragmentIds() {
        val result = validate(
            mapOf(
                PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString(),
                PersonaPackFormat.ENTRY_CONFIG to
                    """{"schema":"persona/v1","slots":{"defaultModel":{"providerId":"","modelId":""},"capabilities":{"memoryScope":"WHAT"}}}""",
                PersonaPackFormat.ENTRY_FRAGMENTS to
                    """{"schema":"persona/v1","fragments":[{"id":"f1","kind":"FACT","content":"a"},{"id":"f1","kind":"FACT","content":"b"}]}""",
            ),
        )
        assertFalse(result.ok)
        assertTrue(result.issues.any { it.code == "field_required" && it.location.contains("defaultModel") })
        assertTrue(result.issues.any { it.code == "field_invalid" && it.location.contains("memoryScope") })
        assertTrue(result.issues.any { it.code == "field_duplicate" && it.location.endsWith("fragments[1].id") })
    }

    private fun validate(entries: Map<String, String>): PersonaPackValidator.PersonaPackValidation =
        PersonaPackValidator.validateZip(
            buildZip(entries.mapValues { (_, value) -> value.toByteArray(Charsets.UTF_8) }),
        )

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
