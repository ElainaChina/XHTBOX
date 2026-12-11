package io.github.sadami3066.sora.runtime.persona

import io.github.sadami3066.sora.runtime.AtomicFileIo
import io.github.sadami3066.sora.runtime.MemoryAccessScope
import io.github.sadami3066.sora.runtime.MemoryDomains
import io.github.sadami3066.sora.runtime.MemoryEvent
import io.github.sadami3066.sora.runtime.MemoryEventFilter
import io.github.sadami3066.sora.runtime.MemoryEventKind
import io.github.sadami3066.sora.runtime.ModelConfig
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * persona/v1 编解码与导出投影（计划书 1.11.1「导出」列）：
 * Bot 设定 + Memory v3 → PersonaPack → zip。只做投影，不复制运行时存储。
 * PERSONAL 域过滤是安全边界：投影表没列的域（WORK / STUDY / 自定义域）一律不进包，宁缺毋滥。
 */
object PersonaPackCodec {

    /** Bot 设定投影输入。绝不包含密钥/凭据字段（secrets/ 域永不导出）。 */
    data class BotSource(
        val name: String,
        val intro: String? = null,
        val defaultModel: ModelConfig? = null,
        val capabilities: PersonaCapabilitySlots? = null,
        val enabledSkills: Set<String> = emptySet(),
        val avatarFile: File? = null,
        /** M3：每 Bot 轻量 KV 的心情与偏好，投影到 state.json。 */
        val mood: String? = null,
        val preferences: List<String> = emptyList(),
    )

    /** 解包产物：保留原始条目供校验器逐条检查（M2 导入先校验后写入时复用）。 */
    class PersonaPackArchive(val entries: Map<String, ByteArray>) {
        fun toPack(): PersonaPack = decode(entries)
    }

    /** listEvents 单次查询上限 500（MemoryStorage 硬约束），投影取最近的 ACTIVE 事件。 */
    private const val EXPORT_EVENT_LIMIT = 500

    // ── 导出投影 ─────────────────────────────────────────────────────

    /**
     * 按 1.11.1 投影表从 Bot 设定 + Memory v3 抽取 persona/v1 数据：
     * - persona.json ← Bot 人设（名称 / 简介 + PERSONAL 域 BOUNDARY 类事件作边界）
     * - persona.config.json ← defaultModel + 能力开关建议
     * - memories/fragments.json ← 双时间线 events（仅 PERSONAL 域）
     * - relationship.json ← 关系类事件投影（PERSONAL 域关系图 + 实体关联事件台账）
     * - state.json.growth ← living profile slug [PersonaPackFormat.GROWTH_TRAITS_SLUG]
     * - state.json.mood / preferences ← Bot 轻量 KV（M3）
     * - diary/ ← 当日 events 聚合渲染的只读 Markdown 归档（M3，不进上下文）
     * - skills/enabled.json ← 工作区工具策略启用技能 id（引用，不复制正文）
     * - assets/ ← Bot 关联头像文件（可选）
     */
    suspend fun project(
        source: BotSource,
        memory: MemoryStore,
    ): PersonaPack = withContext(Dispatchers.IO) {
        val events = memory
            .listEvents(
                MemoryEventFilter(
                    scope = MemoryAccessScope.PERSONAL,
                    domains = setOf(MemoryDomains.PERSONAL),
                    limit = EXPORT_EVENT_LIMIT,
                ),
            )
            // 投影层再做一次域过滤兜底：非 PERSONAL 域数据绝不入包
            .filter { MemoryDomains.normalize(it.domain) == MemoryDomains.PERSONAL }

        val fragments = events.map { event ->
            PersonaFragment(
                id = event.id,
                kind = event.eventKind.wire,
                content = event.content,
                eventTime = event.eventTime,
                recordedAt = if (event.updatedAt > 0L) event.updatedAt else event.createdAt,
                domain = MemoryDomains.PERSONAL,
                tags = event.tags,
            )
        }

        val boundaries = events
            .filter { it.eventKind == MemoryEventKind.BOUNDARY }
            .map { it.content }

        val relations = memory
            .listRelations(scope = MemoryAccessScope.PERSONAL)
            .filter { MemoryDomains.normalize(it.domain) == MemoryDomains.PERSONAL }
            .map { relation ->
                PersonaRelation(
                    from = relation.fromEntityName,
                    to = relation.toEntityName,
                    type = relation.relationType,
                    label = relation.label,
                )
            }

        val ledger = events
            .filter { it.entityNames.isNotEmpty() }
            .map { event ->
                PersonaLedgerEntry(
                    id = event.id,
                    kind = event.eventKind.wire,
                    content = event.content,
                    eventTime = event.eventTime,
                    recordedAt = if (event.updatedAt > 0L) event.updatedAt else event.createdAt,
                )
            }

        val growthTraits = memory
            .getBlockBySlug(PersonaPackFormat.GROWTH_TRAITS_SLUG)
            ?.takeIf { MemoryDomains.normalize(it.domain) == MemoryDomains.PERSONAL }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val mood = source.mood?.trim()?.takeIf { it.isNotEmpty() }
        val preferences = source.preferences
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        PersonaPack(
            persona = PersonaIdentityPack(
                name = source.name.trim(),
                personality = source.intro?.trim()?.takeIf { it.isNotEmpty() },
                boundaries = boundaries,
            ),
            config = source.defaultModel?.let { model ->
                PersonaConfigPack(
                    defaultModel = PersonaModelSlot(
                        providerId = model.providerId,
                        modelId = model.modelId,
                        thinkingLevel = model.thinkingLevel.name,
                    ),
                    capabilities = source.capabilities,
                )
            } ?: source.capabilities?.let { PersonaConfigPack(capabilities = it) },
            fragments = fragments,
            relationship = if (relations.isNotEmpty() || ledger.isNotEmpty()) {
                PersonaRelationshipPack(relations = relations, ledger = ledger)
            } else {
                null
            },
            state = if (growthTraits != null || mood != null || preferences.isNotEmpty()) {
                PersonaStatePack(
                    growthTraits = growthTraits,
                    preferences = preferences,
                    mood = mood,
                )
            } else {
                null
            },
            skills = source.enabledSkills.filter { it.isNotBlank() }.sorted(),
            assets = readAvatarAsset(source.avatarFile),
            diaries = renderDiaries(events),
        )
    }

    // ── zip 打包 ─────────────────────────────────────────────────────

    /** 打包为 zip 并原子写入目标文件。 */
    suspend fun pack(pack: PersonaPack, target: File): Unit = withContext(Dispatchers.IO) {
        AtomicFileIo.writeBytesAtomicallySync(target, packToBytes(pack))
    }

    fun packToBytes(pack: PersonaPack): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.writeEntry(PersonaPackFormat.ENTRY_PERSONA, pack.persona.toJson())
            pack.config?.let { zip.writeEntry(PersonaPackFormat.ENTRY_CONFIG, it.toJson()) }
            if (pack.fragments.isNotEmpty()) {
                zip.writeEntry(
                    PersonaPackFormat.ENTRY_FRAGMENTS,
                    PersonaFragmentsPack(pack.fragments).toJson(),
                )
            }
            pack.relationship?.let { zip.writeEntry(PersonaPackFormat.ENTRY_RELATIONSHIP, it.toJson()) }
            pack.state?.let { zip.writeEntry(PersonaPackFormat.ENTRY_STATE, it.toJson()) }
            if (pack.skills.isNotEmpty()) {
                zip.writeEntry(PersonaPackFormat.ENTRY_SKILLS, PersonaSkillsPack(pack.skills).toJson())
            }
            pack.diaries.entries.sortedBy { it.key }.forEach { (name, markdown) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(markdown.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            pack.assets.entries.sortedBy { it.key }.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    // ── zip 解包 ─────────────────────────────────────────────────────

    suspend fun unpack(file: File): PersonaPackArchive = withContext(Dispatchers.IO) {
        FileInputStream(file).use { input -> readArchive(input) }
    }

    fun unpackArchive(bytes: ByteArray): PersonaPackArchive =
        ByteArrayInputStream(bytes).use { input -> readArchive(input) }

    /** 按已知条目解析为 [PersonaPack]；缺 persona.json、JSON 非法或 schema 不符时抛出异常。 */
    fun decode(entries: Map<String, ByteArray>): PersonaPack {
        val personaRaw = entries[PersonaPackFormat.ENTRY_PERSONA]
            ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_PERSONA, "missing required entry")
        val persona = PersonaIdentityPack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_PERSONA, personaRaw))
            ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_PERSONA, "schema mismatch")
        val config = entries[PersonaPackFormat.ENTRY_CONFIG]?.let {
            PersonaConfigPack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_CONFIG, it))
                ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_CONFIG, "schema mismatch")
        }
        val fragments = entries[PersonaPackFormat.ENTRY_FRAGMENTS]?.let {
            PersonaFragmentsPack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_FRAGMENTS, it))
                ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_FRAGMENTS, "schema mismatch")
        }
        val relationship = entries[PersonaPackFormat.ENTRY_RELATIONSHIP]?.let {
            PersonaRelationshipPack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_RELATIONSHIP, it))
                ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_RELATIONSHIP, "schema mismatch")
        }
        val state = entries[PersonaPackFormat.ENTRY_STATE]?.let {
            PersonaStatePack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_STATE, it))
                ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_STATE, "schema mismatch")
        }
        val skills = entries[PersonaPackFormat.ENTRY_SKILLS]?.let {
            PersonaSkillsPack.fromJson(parsePackEntry(PersonaPackFormat.ENTRY_SKILLS, it))
                ?: throw PersonaPackParseException(PersonaPackFormat.ENTRY_SKILLS, "schema mismatch")
        }
        return PersonaPack(
            persona = persona,
            config = config,
            fragments = fragments?.fragments.orEmpty(),
            relationship = relationship,
            state = state,
            skills = skills?.skills.orEmpty(),
            assets = entries
                .filterKeys { it.startsWith(PersonaPackFormat.ENTRY_ASSETS_DIR) && !it.endsWith("/") },
            diaries = entries
                .filterKeys {
                    it.startsWith(PersonaPackFormat.ENTRY_DIARY_DIR) &&
                        PersonaPackFormat.DIARY_FILE_REGEX.matches(
                            it.removePrefix(PersonaPackFormat.ENTRY_DIARY_DIR),
                        )
                }
                .mapValues { (_, bytes) -> bytes.toString(Charsets.UTF_8) },
        )
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    private fun readArchive(input: InputStream): PersonaPackArchive {
        val entries = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name.isEmpty()) continue
                requireSafeEntryName(name)
                if (entry.isDirectory) continue
                if (entries.size >= PersonaPackFormat.MAX_ENTRIES) {
                    throw PersonaPackUnsafeEntryException(name, "too many entries")
                }
                val bytes = zip.readBounded(name, PersonaPackFormat.MAX_ENTRY_BYTES)
                totalBytes += bytes.size
                if (totalBytes > PersonaPackFormat.MAX_TOTAL_BYTES) {
                    throw PersonaPackUnsafeEntryException(name, "archive too large")
                }
                entries.putIfAbsent(name, bytes)
            }
        }
        return PersonaPackArchive(entries)
    }

    /** 条目名安全检查：拒绝绝对路径、目录穿越、反斜杠等（校验器会再逐条报告一次）。 */
    private fun requireSafeEntryName(name: String) {
        val unsafe = name.startsWith("/") ||
            name.contains("\\") ||
            name.split('/').any { it == ".." } ||
            name.contains(':')
        if (unsafe) {
            throw PersonaPackUnsafeEntryException(name, "unsafe zip entry path")
        }
    }

    private fun ZipOutputStream.writeEntry(name: String, obj: JsonObject) {
        putNextEntry(ZipEntry(name))
        write(obj.toString().toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipInputStream.readBounded(entryName: String, maxBytes: Long): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8 * 1024)
        while (true) {
            val read = read(chunk)
            if (read < 0) break
            if (buffer.size() + read > maxBytes) {
                throw PersonaPackUnsafeEntryException(entryName, "entry exceeds size limit")
            }
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun readAvatarAsset(avatarFile: File?): Map<String, ByteArray> {
        val file = avatarFile?.takeIf { it.isFile } ?: return emptyMap()
        val ext = file.extension.lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: return emptyMap()
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return emptyMap()
        return mapOf("${PersonaPackFormat.ENTRY_ASSETS_DIR}avatar.$ext" to bytes)
    }

    /**
     * M3 diary 导出：按事件时间（缺失时用记录时间）分日聚合为 Markdown，条目名 `diary/YYYY-MM-DD.md`。
     * 不依赖任何「每日 AI 摘要」能力，只渲染已存在的事件；只读归档，导入侧不进上下文。
     */
    private fun renderDiaries(events: List<MemoryEvent>): Map<String, String> {
        if (events.isEmpty()) return emptyMap()
        val zone = ZoneId.systemDefault()
        val byDay = linkedMapOf<LocalDate, MutableList<MemoryEvent>>()
        events.forEach { event ->
            val timestamp = if (event.eventTime > 0L) event.eventTime else event.createdAt
            if (timestamp <= 0L) return@forEach
            val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
            byDay.getOrPut(day) { mutableListOf() }.add(event)
        }
        return byDay.entries
            .sortedBy { it.key }
            .associate { (day, dayEvents) ->
                "${PersonaPackFormat.ENTRY_DIARY_DIR}$day.md" to renderDiary(day, dayEvents, zone)
            }
    }

    private fun renderDiary(day: LocalDate, events: List<MemoryEvent>, zone: ZoneId): String = buildString {
        appendLine("# $day")
        appendLine()
        events
            .sortedBy { event -> if (event.eventTime > 0L) event.eventTime else event.createdAt }
            .forEach { event ->
                val timestamp = if (event.eventTime > 0L) event.eventTime else event.createdAt
                val time = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalTime().format(DIARY_TIME)
                appendLine("- $time · ${event.eventKind.wire} · ${event.content.replace('\n', ' ')}")
                if (event.tags.isNotEmpty()) {
                    appendLine("  ${event.tags.joinToString(" ") { "#$it" }}")
                }
            }
    }.trimEnd() + "\n"

    private val DIARY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}

/** zip 条目名不安全或超出解包限额。 */
class PersonaPackUnsafeEntryException(
    val entry: String,
    reason: String,
) : IllegalStateException("persona pack entry '$entry' unsafe: $reason")
