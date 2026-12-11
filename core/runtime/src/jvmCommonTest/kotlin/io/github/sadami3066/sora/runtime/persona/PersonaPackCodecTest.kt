package io.github.sadami3066.sora.runtime.persona

import io.github.sadami3066.sora.runtime.MemoryDomains
import io.github.sadami3066.sora.runtime.MemoryEntityRef
import io.github.sadami3066.sora.runtime.MemoryEventDraft
import io.github.sadami3066.sora.runtime.MemoryEventKind
import io.github.sadami3066.sora.runtime.MemoryBlockDraft
import io.github.sadami3066.sora.runtime.ModelConfig
import io.github.sadami3066.sora.runtime.ThinkingLevel
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PersonaPackCodecTest {
    private lateinit var rootDir: File
    private val nowMs = 1_760_300_000_000L

    @Before
    fun setUp() {
        rootDir = Files.createTempDirectory("sora-persona-codec").toFile()
    }

    @After
    fun tearDown() {
        rootDir.deleteRecursively()
    }

    private fun store(): MemoryStore = MemoryStore(rootDir, clock = { nowMs })

    /** 按计划书 1.11.1 投影表检查：只有 PERSONAL 域数据入包，WORK / STUDY / 自定义域与域外块一律被过滤。 */
    @Test
    fun projectsOnlyPersonalDomainDataIntoPack() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.FACT,
                    content = "用户住在杭州",
                    domain = MemoryDomains.PERSONAL,
                    entities = listOf(MemoryEntityRef(name = "杭州")),
                ),
            )
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.BOUNDARY,
                    content = "不聊工作群里的事",
                    domain = MemoryDomains.PERSONAL,
                ),
            )
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.FACT,
                    content = "项目排期在周三",
                    domain = MemoryDomains.WORK,
                ),
            )
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.FACT,
                    content = "正在备考",
                    domain = MemoryDomains.STUDY,
                ),
            )
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.EPISODE,
                    content = "体检预约",
                    domain = MemoryDomains.HEALTH,
                ),
            )
            memory.upsertRelation("妈妈", "family_of", "我", domain = MemoryDomains.PERSONAL)
            memory.upsertRelation("张经理", "colleague_of", "我", domain = MemoryDomains.WORK)
            memory.createBlock(
                MemoryBlockDraft(
                    slug = PersonaPackFormat.GROWTH_TRAITS_SLUG,
                    title = "成长特质",
                    purpose = "人格成长",
                    content = "越来越会安慰人",
                    domain = MemoryDomains.PERSONAL,
                ),
            )
            memory.createBlock(
                MemoryBlockDraft(
                    slug = "work_secret",
                    title = "工作机密",
                    purpose = "工作",
                    content = "薪酬谈判细节",
                    domain = MemoryDomains.WORK,
                ),
            )

            val pack = PersonaPackCodec.project(
                PersonaPackCodec.BotSource(
                    name = "小海兔",
                    intro = "随身助手",
                    defaultModel = ModelConfig(providerId = "deepseek", modelId = "chat", thinkingLevel = ThinkingLevel.OFF),
                    enabledSkills = setOf("last30days", "karpathy"),
                ),
                memory,
            )

            assertEquals("小海兔", pack.persona.name)
            assertEquals("随身助手", pack.persona.personality)
            assertEquals(listOf("不聊工作群里的事"), pack.persona.boundaries)

            assertEquals(2, pack.fragments.size)
            assertTrue(pack.fragments.all { it.domain == MemoryDomains.PERSONAL })
            assertTrue(pack.fragments.none { it.content.contains("排期") || it.content.contains("备考") || it.content.contains("体检") })
            assertEquals(nowMs, pack.fragments.first { it.kind == "FACT" }.eventTime)
            assertEquals(nowMs, pack.fragments.first { it.kind == "FACT" }.recordedAt)

            val relationship = pack.relationship
            assertTrue(relationship != null)
            assertEquals(1, relationship!!.relations.size)
            assertEquals("妈妈", relationship.relations[0].from)
            assertEquals("family_of", relationship.relations[0].type)
            assertEquals(1, relationship.ledger.size)
            assertEquals("用户住在杭州", relationship.ledger[0].content)

            assertEquals("越来越会安慰人", pack.state?.growthTraits)
            assertEquals(listOf("karpathy", "last30days"), pack.skills)
            assertEquals("deepseek", pack.config?.defaultModel?.providerId)
            assertEquals("OFF", pack.config?.defaultModel?.thinkingLevel)
        } finally {
            memory.close()
        }
    }

    /** secrets / 域外条目绝不出包：导出 zip 条目名必须全部落在 persona/v1 白名单内。 */
    @Test
    fun exportOnlyWritesWhitelistedEntries() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            val pack = PersonaPackCodec.project(
                PersonaPackCodec.BotSource(name = "小海兔", intro = null),
                memory,
            )
            val entries = readEntryNames(PersonaPackCodec.packToBytes(pack))
            assertEquals(setOf(PersonaPackFormat.ENTRY_PERSONA), entries)
        } finally {
            memory.close()
        }
    }

    /** M3：mood / preferences 投影到 state.json，当日 events 聚合为 diary 只读归档。 */
    @Test
    fun projectsMoodPreferencesAndDailyDiary() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.FACT,
                    content = "用户住在杭州",
                    domain = MemoryDomains.PERSONAL,
                    eventTime = nowMs,
                    tags = listOf("home"),
                ),
            )
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.EPISODE,
                    content = "一起去看了展",
                    domain = MemoryDomains.PERSONAL,
                    eventTime = nowMs + 86_400_000L,
                ),
            )

            val pack = PersonaPackCodec.project(
                PersonaPackCodec.BotSource(
                    name = "小海兔",
                    mood = "  平静  ",
                    preferences = listOf("喜欢简短回复", " ", "喜欢简短回复"),
                ),
                memory,
            )

            assertEquals("平静", pack.state?.mood)
            assertEquals(listOf("喜欢简短回复"), pack.state?.preferences)
            assertEquals(2, pack.diaries.size)
            val first = pack.diaries.entries.sortedBy { it.key }.first()
            assertTrue(first.key.startsWith(PersonaPackFormat.ENTRY_DIARY_DIR))
            assertTrue(PersonaPackFormat.DIARY_FILE_REGEX.matches(first.key.removePrefix(PersonaPackFormat.ENTRY_DIARY_DIR)))
            assertTrue(first.value.contains("用户住在杭州"))
            assertTrue(first.value.contains("#home"))
            assertTrue(pack.diaries.values.any { it.contains("一起去看了展") })
        } finally {
            memory.close()
        }
    }

    @Test
    fun roundTripsPackThroughZipBytes() {
        val pack = PersonaPack(
            persona = PersonaIdentityPack(
                name = "小海兔",
                personality = "随身助手",
                boundaries = listOf("不聊工作"),
            ),
            config = PersonaConfigPack(
                defaultModel = PersonaModelSlot("deepseek", "chat", "OFF"),
                capabilities = PersonaCapabilitySlots(
                    plugins = listOf("ddp-demo"),
                    memoryDispatch = true,
                    memoryScope = "PERSONAL",
                ),
            ),
            fragments = listOf(
                PersonaFragment("f1", "FACT", "用户住在杭州", nowMs, nowMs, tags = listOf("home")),
                PersonaFragment("f2", "BOUNDARY", "不聊工作群里的事", nowMs, nowMs),
            ),
            relationship = PersonaRelationshipPack(
                relations = listOf(PersonaRelation("妈妈", "我", "family_of")),
                ledger = listOf(PersonaLedgerEntry("f1", "FACT", "用户住在杭州", nowMs, nowMs)),
            ),
            state = PersonaStatePack(growthTraits = "越来越会安慰人", mood = "平静", preferences = listOf("喜欢简短回复")),
            skills = listOf("karpathy"),
            assets = mapOf("assets/avatar.png" to byteArrayOf(1, 2, 3)),
            diaries = mapOf("diary/2025-10-01.md" to "# 2025-10-01\n\n- 08:00 · FACT · 用户住在杭州\n"),
        )

        val bytes = PersonaPackCodec.packToBytes(pack)
        val restored = PersonaPackCodec.unpackArchive(bytes).toPack()

        assertEquals("小海兔", restored.persona.name)
        assertEquals(listOf("不聊工作"), restored.persona.boundaries)
        assertEquals("deepseek", restored.config?.defaultModel?.providerId)
        assertTrue(restored.config?.capabilities?.memoryDispatch == true)
        assertEquals(2, restored.fragments.size)
        assertEquals("home", restored.fragments[0].tags.single())
        assertEquals("family_of", restored.relationship?.relations?.single()?.type)
        assertEquals("越来越会安慰人", restored.state?.growthTraits)
        assertEquals("平静", restored.state?.mood)
        assertEquals(listOf("喜欢简短回复"), restored.state?.preferences)
        assertEquals(listOf("karpathy"), restored.skills)
        assertTrue(restored.diaries["diary/2025-10-01.md"]?.contains("用户住在杭州") == true)
        assertTrue(restored.assets["assets/avatar.png"]?.contentEquals(byteArrayOf(1, 2, 3)) == true)
    }

    @Test
    fun packsToTargetFileAndUnpacksBack() = runBlocking {
        val pack = PersonaPack(persona = PersonaIdentityPack(name = "小海兔"))
        val target = File(rootDir, "out/persona.zip")
        PersonaPackCodec.pack(pack, target)
        assertTrue(target.isFile)
        val restored = PersonaPackCodec.unpack(target).toPack()
        assertEquals("小海兔", restored.persona.name)
    }

    @Test
    fun decodeRejectsMissingPersonaEntry() {
        val error = runCatching { PersonaPackCodec.decode(emptyMap()) }.exceptionOrNull()
        assertTrue(error is PersonaPackParseException)
        assertEquals(PersonaPackFormat.ENTRY_PERSONA, (error as PersonaPackParseException).entry)
    }

    @Test
    fun unpackArchiveRejectsUnsafeEntryNames() {
        val traversal = buildZip(mapOf("../evil.json" to "{}"))
        val absolute = buildZip(mapOf("/etc/passwd" to "x"))
        assertTrue(runCatching { PersonaPackCodec.unpackArchive(traversal) }.exceptionOrNull() is PersonaPackUnsafeEntryException)
        assertTrue(runCatching { PersonaPackCodec.unpackArchive(absolute) }.exceptionOrNull() is PersonaPackUnsafeEntryException)
    }

    @Test
    fun decodeIgnoresForeignEntriesAndKeepsAssets() {
        val entries = mapOf(
            PersonaPackFormat.ENTRY_PERSONA to PersonaIdentityPack(name = "小海兔").toJson().toString().toByteArray(),
            "secrets/keys.json" to """{"apiKey":"sk-xxx"}""".toByteArray(),
            "assets/avatar.png" to byteArrayOf(9),
        )
        val pack = PersonaPackCodec.decode(entries)
        assertEquals("小海兔", pack.persona.name)
        assertTrue(pack.assets["assets/avatar.png"]?.contentEquals(byteArrayOf(9)) == true)
        assertNull(pack.state)
    }

    private fun readEntryNames(bytes: ByteArray): Set<String> {
        val names = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) names.add(entry.name)
            }
        }
        return names
    }

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
