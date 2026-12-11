package io.github.sadami3066.sora.runtime.persona

import io.github.sadami3066.sora.runtime.MemoryAccessScope
import io.github.sadami3066.sora.runtime.MemoryBlockDraft
import io.github.sadami3066.sora.runtime.MemoryBlockInjectionMode
import io.github.sadami3066.sora.runtime.MemoryDomains
import io.github.sadami3066.sora.runtime.MemoryEventDraft
import io.github.sadami3066.sora.runtime.MemoryEventFilter
import io.github.sadami3066.sora.runtime.MemoryEventKind
import io.github.sadami3066.sora.runtime.MemoryEventTimePrecision
import io.github.sadami3066.sora.runtime.MemoryInjectionBudget
import io.github.sadami3066.sora.runtime.MemorySettings
import io.github.sadami3066.sora.runtime.MemorySourceKind
import io.github.sadami3066.sora.runtime.memory.MemoryLimits
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 导入报告的清单条目：code 稳定，detail 只用于展示。 */
data class PersonaImportLine(
    val code: String,
    val detail: String,
) {
    companion object {
        const val CODE_EVENTS = "events"
        const val CODE_EVENTS_DUPLICATE = "events_duplicate"
        const val CODE_EVENTS_BUDGET = "events_budget"
        const val CODE_EVENTS_TRUNCATED = "events_truncated"
        const val CODE_LEDGER = "ledger"
        const val CODE_RELATIONS = "relations"
        const val CODE_RELATIONS_DUPLICATE = "relations_duplicate"
        const val CODE_RELATIONS_BUDGET = "relations_budget"
        const val CODE_DIRECTORY_BUDGET = "directory_budget"
        const val CODE_GROWTH = "growth"
        const val CODE_GROWTH_TRUNCATED = "growth_truncated"
        const val CODE_PROFILE_BUDGET = "profile_budget"
        const val CODE_PREFERENCES_DEFERRED = "preferences_deferred"
    }
}

/** 导入结果：成功 / 跳过 / 降级三张清单，供报告页原样展示。 */
data class PersonaImportReport(
    val imported: List<PersonaImportLine> = emptyList(),
    val skipped: List<PersonaImportLine> = emptyList(),
    val degraded: List<PersonaImportLine> = emptyList(),
    val importedEventCount: Int = 0,
    val importedRelationCount: Int = 0,
) {
    val ok: Boolean get() = imported.isNotEmpty() || skipped.isEmpty()
}

/** 导入开关：字段级确认由 UI 决定，这里只按开关执行。 */
data class PersonaImportOptions(
    val importMemories: Boolean = true,
    val importRelations: Boolean = true,
    val importGrowth: Boolean = true,
)

/**
 * M2 人格包导入摄取（计划书 1.11.2 M2 第 1、3 条）：
 * 只写入 Memory v3 的既有表（events / relations / living profile），不建第二套人格存储。
 * - 分批次摄取（每批 [BATCH_SIZE] 条），每批结束再判预算，避免超预算写入；
 * - 四预算（PROFILE / RELATIONS / EVENTS / DIRECTORY）按注入字符预算的余量判断；
 * - 内容哈希去重：同一内容（忽略空白与大小写）在既有记忆与本次导入内只保留一条；
 * - 时间戳保留：fragment.eventTime → eventTime（精度 MINUTE），不因导入变成「今天」；
 * - origin 标记：sourceKind = MIGRATION_V2 + 固定标签 [ORIGIN_TAG]，便于事后区分与回滚。
 */
class PersonaPackImporter(
    private val memory: MemoryStore,
    private val budget: MemoryInjectionBudget = MemoryInjectionBudget(),
) {

    suspend fun ingest(
        pack: PersonaPack,
        options: PersonaImportOptions = PersonaImportOptions(),
    ): PersonaImportReport = withContext(Dispatchers.IO) {
        val imported = mutableListOf<PersonaImportLine>()
        val skipped = mutableListOf<PersonaImportLine>()
        val degraded = mutableListOf<PersonaImportLine>()

        val existingEvents = memory.listEvents(
            MemoryEventFilter(
                scope = MemoryAccessScope.PERSONAL,
                domains = setOf(MemoryDomains.PERSONAL),
                limit = EXISTING_EVENT_LIMIT,
            ),
        )
        val seenHashes = existingEvents.mapTo(mutableSetOf()) { contentHash(it.content) }
        var eventsUsedChars = existingEvents.sumOf { it.content.length }

        var importedEvents = 0
        if (options.importMemories) {
            val eventsCap = sectionCap(
                explicit = budget.eventsMaxChars,
                defaultChars = MemoryInjectionBudget.DEFAULT_PERSONAL_EVENTS_CHARS,
                minChars = MemoryInjectionBudget.MIN_AUTO_EVENTS_CHARS,
            )
            // 边界在导出侧来自 BOUNDARY 类事件，导入回去仍落 events，保持往返一致。
            val boundaryDrafts = pack.persona.boundaries.map { boundary ->
                FragmentDraft(
                    kind = MemoryEventKind.BOUNDARY,
                    content = boundary,
                    tags = emptyList(),
                    eventTime = 0L,
                )
            }
            val candidates = boundaryDrafts + pack.fragments.map { fragment ->
                FragmentDraft(
                    kind = MemoryEventKind.fromWire(fragment.kind) ?: MemoryEventKind.FACT,
                    content = fragment.content,
                    tags = fragment.tags,
                    eventTime = fragment.eventTime,
                )
            } + pack.relationship?.ledger.orEmpty().map { entry ->
                FragmentDraft(
                    kind = MemoryEventKind.fromWire(entry.kind) ?: MemoryEventKind.EPISODE,
                    content = entry.content,
                    tags = emptyList(),
                    eventTime = entry.eventTime,
                )
            }

            candidates.chunked(BATCH_SIZE).forEach { batch ->
                batch.forEach item@{ draft ->
                    val content = MemoryLimits.clampText(draft.content, MemoryLimits.MAX_CONTENT_CHARS)
                    if (draft.content.length > content.length) {
                        degraded += PersonaImportLine(
                            PersonaImportLine.CODE_EVENTS_TRUNCATED,
                            "条目超长已截断至 ${content.length} 字",
                        )
                    }
                    val hash = contentHash(content)
                    if (!seenHashes.add(hash)) {
                        skipped += PersonaImportLine(
                            PersonaImportLine.CODE_EVENTS_DUPLICATE,
                            "内容重复已跳过：${preview(content)}",
                        )
                        return@item
                    }
                    val cost = content.length
                    if (!fitsWithin(eventsCap, eventsUsedChars, cost)) {
                        skipped += PersonaImportLine(
                            PersonaImportLine.CODE_EVENTS_BUDGET,
                            "事件预算不足已跳过：${preview(content)}",
                        )
                        return@item
                    }
                    memory.saveEvent(
                        MemoryEventDraft(
                            eventKind = draft.kind,
                            content = content,
                            tags = (draft.tags + ORIGIN_TAG)
                                .distinct()
                                .take(MemoryLimits.MAX_TAGS_PER_EVENT),
                            domain = MemoryDomains.PERSONAL,
                            eventTime = draft.eventTime.takeIf { it > 0L },
                            eventTimePrecision = if (draft.eventTime > 0L) {
                                MemoryEventTimePrecision.EXACT
                            } else {
                                MemoryEventTimePrecision.DAY
                            },
                            sourceKind = MemorySourceKind.MIGRATION_V2,
                            sourceQuote = PersonaPackFormat.SCHEMA,
                        ),
                    )
                    eventsUsedChars += cost
                    importedEvents += 1
                }
            }
            if (importedEvents > 0) {
                imported += PersonaImportLine(
                    PersonaImportLine.CODE_EVENTS,
                    "已导入 $importedEvents 条记忆（事件时间已保留）",
                )
            }
        }

        var importedRelations = 0
        if (options.importRelations) {
            val existingRelations = memory
                .listRelations(scope = MemoryAccessScope.PERSONAL)
                .mapTo(mutableSetOf()) { relationKey(it.fromEntityName, it.relationType, it.toEntityName) }
            val relationsCap = sectionCap(
                explicit = budget.relationsMaxChars,
                defaultChars = MemoryInjectionBudget.DEFAULT_PERSONAL_RELATIONS_CHARS,
                minChars = MemoryInjectionBudget.MIN_AUTO_RELATIONS_CHARS,
            )
            val directoryCap = sectionCap(
                explicit = budget.directoryMaxChars,
                defaultChars = MemoryInjectionBudget.DEFAULT_PERSONAL_DIRECTORY_CHARS,
                minChars = MemoryInjectionBudget.MIN_AUTO_DIRECTORY_CHARS,
            )
            var relationsUsedChars = memory
                .listRelations(scope = MemoryAccessScope.PERSONAL)
                .sumOf { relationCost(it.fromEntityName, it.relationType, it.toEntityName, it.label) }
            val knownEntities = memory
                .listEntities(scope = MemoryAccessScope.PERSONAL)
                .mapTo(mutableSetOf()) { it.canonicalName.lowercase(Locale.ROOT) }
            var directoryUsedChars = knownEntities.sumOf { it.length }

            pack.relationship?.relations.orEmpty().chunked(BATCH_SIZE).forEach { batch ->
                batch.forEach relation@{ relation ->
                    val key = relationKey(relation.from, relation.type, relation.to)
                    if (!existingRelations.add(key)) {
                        skipped += PersonaImportLine(
                            PersonaImportLine.CODE_RELATIONS_DUPLICATE,
                            "关系重复已跳过：${relation.from} —${relation.type}→ ${relation.to}",
                        )
                        return@relation
                    }
                    val newEntityChars = listOf(relation.from, relation.to)
                        .filter { it.lowercase(Locale.ROOT) !in knownEntities }
                        .distinctBy { it.lowercase(Locale.ROOT) }
                        .sumOf { it.length }
                    if (!fitsWithin(directoryCap, directoryUsedChars, newEntityChars)) {
                        skipped += PersonaImportLine(
                            PersonaImportLine.CODE_DIRECTORY_BUDGET,
                            "实体目录预算不足已跳过：${relation.from} —${relation.type}→ ${relation.to}",
                        )
                        return@relation
                    }
                    val cost = relationCost(relation.from, relation.type, relation.to, relation.label)
                    if (!fitsWithin(relationsCap, relationsUsedChars, cost)) {
                        skipped += PersonaImportLine(
                            PersonaImportLine.CODE_RELATIONS_BUDGET,
                            "关系预算不足已跳过：${relation.from} —${relation.type}→ ${relation.to}",
                        )
                        return@relation
                    }
                    memory.upsertRelation(
                        fromEntityName = relation.from,
                        relationType = relation.type,
                        toEntityName = relation.to,
                        label = relation.label,
                        domain = MemoryDomains.PERSONAL,
                    )
                    directoryUsedChars += newEntityChars
                    knownEntities += listOf(relation.from, relation.to)
                        .map { it.lowercase(Locale.ROOT) }
                    relationsUsedChars += cost
                    importedRelations += 1
                }
            }
            if (importedRelations > 0) {
                imported += PersonaImportLine(
                    PersonaImportLine.CODE_RELATIONS,
                    "已导入 $importedRelations 条关系",
                )
            }
        }

        val growthTraits = pack.state?.growthTraits
        if (!growthTraits.isNullOrBlank()) {
            if (!options.importGrowth) {
                skipped += PersonaImportLine(PersonaImportLine.CODE_GROWTH, "未勾选成长特质，已跳过")
            } else {
                val profileCap = sectionCap(
                    explicit = budget.profileMaxChars,
                    defaultChars = MemoryInjectionBudget.DEFAULT_PERSONAL_PROFILE_CHARS,
                    minChars = MemoryInjectionBudget.MIN_AUTO_PROFILE_CHARS,
                )
                val profileUsed = memory
                    .listBlocks(includeArchived = false)
                    .sumOf { it.content.length }
                val remaining = if (profileCap == MemorySettings.INJECTION_UNLIMITED) {
                    Int.MAX_VALUE
                } else {
                    profileCap - profileUsed
                }
                if (remaining <= 0) {
                    skipped += PersonaImportLine(
                        PersonaImportLine.CODE_PROFILE_BUDGET,
                        "PROFILE 预算已满，成长特质未写入",
                    )
                } else {
                    val clipped = MemoryLimits.clampText(
                        growthTraits,
                        minOf(remaining, MemoryLimits.MAX_BLOCK_CONTENT_CHARS),
                    )
                    if (clipped.length < growthTraits.length) {
                        degraded += PersonaImportLine(
                            PersonaImportLine.CODE_GROWTH_TRUNCATED,
                            "成长特质超出 PROFILE 余量，已截断至 ${clipped.length} 字",
                        )
                    }
                    writeGrowthTraits(clipped)
                    imported += PersonaImportLine(
                        PersonaImportLine.CODE_GROWTH,
                        "已写入成长特质（living profile ${PersonaPackFormat.GROWTH_TRAITS_SLUG}）",
                    )
                }
            }
        }

        val preferences = pack.state?.preferences.orEmpty().filter { it.isNotBlank() }
        if (preferences.isNotEmpty()) {
            // 偏好不落 Memory 表：由 App 侧 Bot 状态 KV 接管，注入链路见 PersonaStatePrompt（M3）。
            degraded += PersonaImportLine(
                PersonaImportLine.CODE_PREFERENCES_DEFERRED,
                "${preferences.size} 条偏好已收下，由 Bot 状态注入会话前缀",
            )
        }

        PersonaImportReport(
            imported = imported,
            skipped = skipped,
            degraded = degraded,
            importedEventCount = importedEvents,
            importedRelationCount = importedRelations,
        )
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    private suspend fun writeGrowthTraits(content: String) {
        val existing = memory.getBlockBySlug(PersonaPackFormat.GROWTH_TRAITS_SLUG)
        if (existing != null) {
            memory.updateBlock(
                id = existing.id,
                content = content,
                domain = MemoryDomains.PERSONAL,
                injectionMode = MemoryBlockInjectionMode.ALWAYS,
            )
        } else {
            memory.createBlock(
                MemoryBlockDraft(
                    slug = PersonaPackFormat.GROWTH_TRAITS_SLUG,
                    title = "成长特质",
                    purpose = "人格包导入的成长特质投影（growth/traits），供对话注入",
                    content = content,
                    domain = MemoryDomains.PERSONAL,
                    injectionMode = MemoryBlockInjectionMode.ALWAYS,
                ),
            )
        }
    }

    private fun sectionCap(explicit: Int?, defaultChars: Int, minChars: Int): Int =
        explicit ?: MemoryInjectionBudget.autoSectionChars(defaultChars, budget.totalMaxChars, minChars)

    private fun fitsWithin(cap: Int, used: Int, cost: Int): Boolean = when {
        cap == MemorySettings.INJECTION_UNLIMITED -> true
        cap <= 0 -> false
        else -> used + cost <= cap
    }

    private fun contentHash(content: String): String {
        val normalized = content.trim().replace(WHITESPACE, " ").lowercase(Locale.ROOT)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun relationKey(from: String, type: String, to: String): String =
        "${from.trim().lowercase(Locale.ROOT)}|${type.trim().lowercase(Locale.ROOT)}|${to.trim().lowercase(Locale.ROOT)}"

    private fun relationCost(from: String, type: String, to: String, label: String?): Int =
        from.length + type.length + to.length + (label?.length ?: 0)

    private fun preview(content: String): String =
        content.replace(WHITESPACE, " ").trim().take(24)

    private data class FragmentDraft(
        val kind: MemoryEventKind,
        val content: String,
        val tags: List<String>,
        val eventTime: Long,
    )

    companion object {
        /** 导入来源标记：与既有「迁移/导入」来源一致，不新增枚举值。 */
        const val ORIGIN_TAG = "persona-import"

        private const val BATCH_SIZE = 50
        private const val EXISTING_EVENT_LIMIT = 500
        private val WHITESPACE = Regex("\\s+")
    }
}
