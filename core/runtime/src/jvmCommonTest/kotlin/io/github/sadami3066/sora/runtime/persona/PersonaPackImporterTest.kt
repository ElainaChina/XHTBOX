package io.github.sadami3066.sora.runtime.persona

import io.github.sadami3066.sora.runtime.MemoryAccessScope
import io.github.sadami3066.sora.runtime.MemoryDomains
import io.github.sadami3066.sora.runtime.MemoryEventDraft
import io.github.sadami3066.sora.runtime.MemoryEventFilter
import io.github.sadami3066.sora.runtime.MemoryEventKind
import io.github.sadami3066.sora.runtime.MemoryInjectionBudget
import io.github.sadami3066.sora.runtime.MemorySettings
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PersonaPackImporterTest {
    private lateinit var rootDir: File
    private val nowMs = 1_760_300_000_000L
    private val fragmentEventTime = 1_700_000_000_000L

    @Before
    fun setUp() {
        rootDir = Files.createTempDirectory("sora-persona-import").toFile()
    }

    @After
    fun tearDown() {
        rootDir.deleteRecursively()
    }

    private fun store(): MemoryStore = MemoryStore(rootDir, clock = { nowMs })

    private fun pack(
        fragments: List<PersonaFragment> = emptyList(),
        relations: List<PersonaRelation> = emptyList(),
        growth: String? = null,
        preferences: List<String> = emptyList(),
    ): PersonaPack = PersonaPack(
        persona = PersonaIdentityPack(name = "阿奈", personality = "安静"),
        fragments = fragments,
        relationship = if (relations.isEmpty()) null else PersonaRelationshipPack(relations = relations),
        state = if (growth == null && preferences.isEmpty()) {
            null
        } else {
            PersonaStatePack(growthTraits = growth, preferences = preferences)
        },
    )

    /** 摄取：事件时间保留、origin 标记可查、内容重复跳过。 */
    @Test
    fun ingestKeepsEventTimeMarksOriginAndSkipsDuplicates() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            memory.saveEvent(
                MemoryEventDraft(
                    eventKind = MemoryEventKind.FACT,
                    content = "重复内容",
                    domain = MemoryDomains.PERSONAL,
                ),
            )
            val report = PersonaPackImporter(memory).ingest(
                pack(
                    fragments = listOf(
                        PersonaFragment(
                            id = "f1",
                            kind = "EPISODE",
                            content = "重复内容",
                            eventTime = fragmentEventTime,
                            recordedAt = fragmentEventTime,
                        ),
                        PersonaFragment(
                            id = "f2",
                            kind = "FACT",
                            content = "阿奈开始用日记本",
                            eventTime = fragmentEventTime,
                            recordedAt = fragmentEventTime,
                        ),
                    ),
                ),
            )

            assertEquals(1, report.importedEventCount)
            assertTrue(
                report.skipped.any { it.code == PersonaImportLine.CODE_EVENTS_DUPLICATE },
            )
            val events = memory.listEvents(
                MemoryEventFilter(scope = MemoryAccessScope.PERSONAL, limit = 50),
            )
            val imported = events.first { it.content == "阿奈开始用日记本" }
            assertEquals(fragmentEventTime, imported.eventTime)
            assertTrue(imported.tags.contains(PersonaPackImporter.ORIGIN_TAG))
        } finally {
            memory.close()
        }
    }

    /** 预算：事件分区被关闭（SECTION_DISABLED）时全部拒收，并在报告里给出预算跳过条目（不静默丢弃）。 */
    @Test
    fun ingestRespectsEventsBudget() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            val report = PersonaPackImporter(
                memory,
                budget = MemoryInjectionBudget(
                    totalMaxChars = MemoryInjectionBudget.DEFAULT_PERSONAL_EVENTS_CHARS,
                    eventsMaxChars = MemorySettings.SECTION_DISABLED,
                ),
            ).ingest(
                pack(
                    fragments = listOf(
                        PersonaFragment(
                            id = "f1",
                            kind = "FACT",
                            content = "预算外的记忆",
                            eventTime = fragmentEventTime,
                            recordedAt = fragmentEventTime,
                        ),
                    ),
                ),
            )

            assertEquals(0, report.importedEventCount)
            assertTrue(report.skipped.any { it.code == PersonaImportLine.CODE_EVENTS_BUDGET })
        } finally {
            memory.close()
        }
    }

    /** 关系去重 + 成长特质落 living profile slug，重复导入不产生第二份。 */
    @Test
    fun ingestWritesRelationsAndGrowthTraitsIdempotently() = runBlocking {
        val memory = store()
        try {
            memory.ensure()
            val importer = PersonaPackImporter(memory)
            val target = pack(
                relations = listOf(
                    PersonaRelation(from = "妈妈", to = "阿奈", type = "family_of"),
                ),
                growth = "越来越愿意主动分享日常",
                preferences = listOf("喜欢简短回复"),
            )

            val first = importer.ingest(target)
            val second = importer.ingest(target)

            assertEquals(1, first.importedRelationCount)
            assertEquals(0, second.importedRelationCount)
            assertTrue(
                second.skipped.any { it.code == PersonaImportLine.CODE_RELATIONS_DUPLICATE },
            )
            assertEquals(
                "越来越愿意主动分享日常",
                memory.getBlockBySlug(PersonaPackFormat.GROWTH_TRAITS_SLUG)?.content,
            )
            assertEquals(
                1,
                memory.listRelations(scope = MemoryAccessScope.PERSONAL)
                    .count { it.relationType == "family_of" },
            )
            assertTrue(
                first.degraded.any { it.code == PersonaImportLine.CODE_PREFERENCES_DEFERRED },
            )
        } finally {
            memory.close()
        }
    }
}
