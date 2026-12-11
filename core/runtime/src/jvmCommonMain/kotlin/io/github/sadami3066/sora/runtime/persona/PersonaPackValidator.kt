package io.github.sadami3066.sora.runtime.persona

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * persona/v1 结构校验器（M2 导入复用）：输出逐条错误清单，FAIL 时按第一条定位。
 * 检查四类：zip 条目安全（穿越 / 绝对路径 / 炸弹限额）、条目白名单、schema 版本与必填字段、域白名单。
 * 永不执行包内任何内容，只读检查。
 */
object PersonaPackValidator {

    /** 单条校验问题：code 稳定，location 指向 zip 条目或包内字段路径。 */
    data class PersonaPackIssue(
        val code: String,
        val message: String,
        val location: String,
    )

    data class PersonaPackValidation(val issues: List<PersonaPackIssue>) {
        val ok: Boolean get() = issues.isEmpty()
        val firstFailure: PersonaPackIssue? get() = issues.firstOrNull()
    }

    fun validateZip(file: File): PersonaPackValidation = runCatching {
        FileInputStream(file).use { validateStream(it) }
    }.getOrElse { error -> singleIssue("zip_unreadable", "无法读取压缩包：${error.message ?: error.javaClass.simpleName}") }

    fun validateZip(bytes: ByteArray): PersonaPackValidation = runCatching {
        ByteArrayInputStream(bytes).use { validateStream(it) }
    }.getOrElse { error -> singleIssue("zip_unreadable", "无法读取压缩包：${error.message ?: error.javaClass.simpleName}") }

    /** 对已解包条目做结构校验（zip 安全检查由 [validateZip] / [validateStream] 完成）。 */
    fun validateArchive(entries: Map<String, ByteArray>): PersonaPackValidation {
        val issues = mutableListOf<PersonaPackIssue>()
        issues += checkEntryWhitelist(entries.keys)
        if (PersonaPackFormat.ENTRY_PERSONA !in entries) {
            issues += missingEntry(PersonaPackFormat.ENTRY_PERSONA)
        }
        entries.forEach { (name, bytes) ->
            if (bytes.size > PersonaPackFormat.MAX_ENTRY_BYTES) {
                issues += PersonaPackIssue("entry_too_large", "条目超出大小上限", name)
            }
            if (name.startsWith(PersonaPackFormat.ENTRY_DIARY_DIR) && bytes.isEmpty()) {
                issues += PersonaPackIssue("field_required", "日记归档不能为空", name)
            }
        }
        if (PersonaPackFormat.ENTRY_PERSONA in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_PERSONA, entries[PersonaPackFormat.ENTRY_PERSONA], ::validatePersona)
        }
        if (PersonaPackFormat.ENTRY_CONFIG in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_CONFIG, entries[PersonaPackFormat.ENTRY_CONFIG], ::validateConfig)
        }
        if (PersonaPackFormat.ENTRY_FRAGMENTS in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_FRAGMENTS, entries[PersonaPackFormat.ENTRY_FRAGMENTS], ::validateFragments)
        }
        if (PersonaPackFormat.ENTRY_RELATIONSHIP in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_RELATIONSHIP, entries[PersonaPackFormat.ENTRY_RELATIONSHIP], ::validateRelationship)
        }
        if (PersonaPackFormat.ENTRY_STATE in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_STATE, entries[PersonaPackFormat.ENTRY_STATE], ::validateState)
        }
        if (PersonaPackFormat.ENTRY_SKILLS in entries) {
            issues += validateJsonFile(PersonaPackFormat.ENTRY_SKILLS, entries[PersonaPackFormat.ENTRY_SKILLS], ::validateSkills)
        }
        return PersonaPackValidation(issues)
    }

    // ── zip 级检查（逐条报告，不抛异常） ─────────────────────────────

    private fun validateStream(input: InputStream): PersonaPackValidation {
        val head = ByteArray(4)
        var filled = 0
        while (filled < head.size) {
            val read = input.read(head, filled, head.size - filled)
            if (read < 0) break
            filled += read
        }
        // 非 zip 数据（缺 PK 魔数）直接判 zip_unreadable，避免误报成「缺条目」。
        if (filled < 2 || head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
            return singleIssue("zip_unreadable", "无法读取压缩包：不是有效的 zip 数据")
        }
        val buffered = SequenceInputStream(ByteArrayInputStream(head, 0, filled), input)
        val entries = LinkedHashMap<String, ByteArray>()
        val issues = mutableListOf<PersonaPackIssue>()
        var totalBytes = 0L
        ZipInputStream(buffered).use { zip ->
            while (true) {
                val entry: ZipEntry = zip.nextEntry ?: break
                val name = entry.name
                if (name.isEmpty()) continue
                if (isUnsafeEntryName(name)) {
                    issues += PersonaPackIssue("entry_unsafe", "zip 条目路径不安全（绝对路径或目录穿越）", name)
                    continue
                }
                if (entry.isDirectory) continue
                if (entries.size >= PersonaPackFormat.MAX_ENTRIES) {
                    issues += PersonaPackIssue("too_many_entries", "压缩包条目数超出上限", name)
                    break
                }
                val bytes = readBounded(zip, PersonaPackFormat.MAX_ENTRY_BYTES)
                if (bytes == null) {
                    issues += PersonaPackIssue("entry_too_large", "单条目超出大小上限", name)
                    continue
                }
                totalBytes += bytes.size
                if (totalBytes > PersonaPackFormat.MAX_TOTAL_BYTES) {
                    issues += PersonaPackIssue("entry_too_large", "压缩包总大小超出上限", name)
                    break
                }
                entries.putIfAbsent(name, bytes)
            }
        }
        issues += validateArchive(entries).issues
        return PersonaPackValidation(issues)
    }

    private fun readBounded(zip: ZipInputStream, maxBytes: Long): ByteArray? {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8 * 1024)
        while (true) {
            val read = zip.read(chunk)
            if (read < 0) break
            if (buffer.size() + read > maxBytes) return null
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun isUnsafeEntryName(name: String): Boolean =
        name.startsWith("/") ||
            name.contains("\\") ||
            name.contains(':') ||
            name.split('/').any { it == ".." }

    private fun checkEntryWhitelist(names: Collection<String>): List<PersonaPackIssue> =
        names.mapNotNull { name ->
            val known = name in PersonaPackFormat.KNOWN_ENTRIES ||
                (name.startsWith(PersonaPackFormat.ENTRY_ASSETS_DIR) &&
                    !name.endsWith("/") &&
                    name.removePrefix(PersonaPackFormat.ENTRY_ASSETS_DIR)
                        .split('/')
                        .all { it.isNotBlank() } &&
                    name.count { it == '/' } == 1) ||
                (name.startsWith(PersonaPackFormat.ENTRY_DIARY_DIR) &&
                    name.count { it == '/' } == 1 &&
                    PersonaPackFormat.DIARY_FILE_REGEX.matches(
                        name.removePrefix(PersonaPackFormat.ENTRY_DIARY_DIR),
                    ))
            if (known) {
                null
            } else {
                PersonaPackIssue(
                    "entry_unknown",
                    "条目不在 persona/v1 白名单内（域外数据一律拒收）",
                    name,
                )
            }
        }

    // ── 各文件结构检查（输入为已解析 JSON；解析失败在此处统一上报） ──

    private fun validateJsonFile(
        entry: String,
        raw: ByteArray?,
        check: (JsonObject, MutableList<PersonaPackIssue>) -> Unit,
    ): List<PersonaPackIssue> {
        val issues = mutableListOf<PersonaPackIssue>()
        val root = try {
            parsePackEntry(entry, raw ?: ByteArray(0))
        } catch (error: PersonaPackParseException) {
            return listOf(
                PersonaPackIssue("json_invalid", "JSON 解析失败：${error.message ?: "malformed JSON"}", entry),
            )
        }
        if (root.text("schema") != PersonaPackFormat.SCHEMA) {
            issues += PersonaPackIssue(
                "schema_version",
                "schema 版本必须为 ${PersonaPackFormat.SCHEMA}",
                entry,
            )
            return issues
        }
        check(root, issues)
        return issues
    }

    private fun validatePersona(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        val identity = root["identity"] as? JsonObject
        val name = identity?.text("name")?.trim().orEmpty()
        if (name.isEmpty()) {
            issues += requiredField("${PersonaPackFormat.ENTRY_PERSONA}#identity.name")
        }
        root.stringList("boundaries").forEachIndexed { index, boundary ->
            if (boundary.isBlank()) {
                issues += PersonaPackIssue("field_required", "边界条目不能为空", "persona.json#boundaries[$index]")
            }
        }
    }

    private fun validateConfig(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        val slots = root["slots"] as? JsonObject ?: return
        val model = slots["defaultModel"] as? JsonObject
        if (model != null) {
            val providerId = model.text("providerId")?.trim().orEmpty()
            val modelId = model.text("modelId")?.trim().orEmpty()
            if (providerId.isEmpty() || modelId.isEmpty()) {
                issues += requiredField("persona.config.json#slots.defaultModel.{providerId,modelId}")
            }
        }
        val capabilities = slots["capabilities"] as? JsonObject
        val scope = capabilities?.text("memoryScope")?.trim()
        if (scope != null && scope !in setOf("PERSONAL", "WORK_ONLY", "OFF")) {
            issues += PersonaPackIssue(
                "field_invalid",
                "memoryScope 取值只能是 PERSONAL / WORK_ONLY / OFF",
                "persona.config.json#slots.capabilities.memoryScope",
            )
        }
    }

    private fun validateFragments(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        val array = root["fragments"] as? JsonArray ?: return
        val seenIds = mutableSetOf<String>()
        array.forEachIndexed { index, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            val location = "memories/fragments.json#fragments[$index]"
            val id = item.text("id")?.trim().orEmpty()
            if (id.isEmpty()) {
                issues += requiredField("$location.id")
            } else if (!seenIds.add(id)) {
                issues += PersonaPackIssue("field_duplicate", "fragment id 重复", "$location.id")
            }
            if (item.text("kind")?.trim().isNullOrEmpty()) {
                issues += requiredField("$location.kind")
            }
            if (item.text("content").isNullOrEmpty()) {
                issues += requiredField("$location.content")
            }
            val domain = item.text("domain")?.trim()
            if (domain != PersonaPackFormat.ALLOWED_DOMAIN) {
                issues += PersonaPackIssue(
                    "domain_not_allowed",
                    "包内记忆域只允许 ${PersonaPackFormat.ALLOWED_DOMAIN}（域外数据一律拒收）",
                    "$location.domain",
                )
            }
        }
    }

    private fun validateRelationship(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        val relations = root["relations"] as? JsonArray
        relations?.forEachIndexed { index, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            val location = "relationship.json#relations[$index]"
            if (item.text("from")?.trim().isNullOrEmpty() ||
                item.text("to")?.trim().isNullOrEmpty() ||
                item.text("type")?.trim().isNullOrEmpty()
            ) {
                issues += requiredField("$location.{from,to,type}")
            }
        }
        val ledger = root["ledger"] as? JsonArray
        ledger?.forEachIndexed { index, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            if (item.text("content").isNullOrEmpty()) {
                issues += requiredField("relationship.json#ledger[$index].content")
            }
        }
    }

    private fun validateState(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        // growth.traits / preferences 均为可选字段，M1 无必填项
    }

    private fun validateSkills(root: JsonObject, issues: MutableList<PersonaPackIssue>) {
        root.stringList("skills").forEachIndexed { index, skill ->
            if (skill.isBlank()) {
                issues += PersonaPackIssue("field_required", "技能 id 不能为空", "skills/enabled.json#skills[$index]")
            }
        }
    }

    // ── 小工具 ───────────────────────────────────────────────────────

    private fun requiredField(location: String): PersonaPackIssue =
        PersonaPackIssue("field_required", "必填字段缺失或为空", location)

    private fun missingEntry(entry: String): PersonaPackIssue =
        PersonaPackIssue("entry_missing", "缺少必需条目 $entry", entry)

    private fun singleIssue(code: String, message: String): PersonaPackValidation =
        PersonaPackValidation(listOf(PersonaPackIssue(code, message, "-")))

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.stringList(key: String): List<String> {
        val array = this[key] as? JsonArray ?: return emptyList()
        return array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }
}
