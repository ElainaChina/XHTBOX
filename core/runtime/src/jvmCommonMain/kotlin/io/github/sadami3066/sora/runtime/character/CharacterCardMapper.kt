package io.github.sadami3066.sora.runtime.character

/**
 * CCv3 ↔ Bot 设定文档（`AGENTS.md`）映射（F6-01 / M1）。
 *
 * 现状约束：Bot 只有 `name / avatar / intro` 三个结构字段，人设正文由工作区 `AGENTS.md` 承载
 * （`AgentDocStore`，上限 64 KB，`AGENTS.override.md` 优先）。因此映射不是「字段 → 字段」，
 * 而是「卡片 → 设定文档中一段带标记的文字」，反向解析靠同一组标记。
 *
 * 标记之外的用户正文一律保留（[applyToDoc] 只替换标记区间），避免导入卡覆盖用户手写设定。
 */
object CharacterCardMapper {
    const val BEGIN = "<!-- xhtbox:character:begin -->"
    const val END = "<!-- xhtbox:character:end -->"
    private const val FIELD_PREFIX = "<!-- xhtbox:character:field:"
    private const val FIELD_SUFFIX = " -->"
    const val DEFAULT_MAX_BYTES = 56 * 1024

    data class RenderResult(val block: String, val warnings: List<String>)

    data class MergeResult(val doc: String, val warnings: List<String>)

    /** 把整张卡渲染成设定文档（覆盖标记区间，保留其余正文）。 */
    fun applyToDoc(existing: String?, card: CharacterCardV3, maxBytes: Int = DEFAULT_MAX_BYTES): MergeResult {
        val render = renderBlock(card, maxBytes)
        val base = existing.orEmpty()
        val begin = base.indexOf(BEGIN)
        val end = if (begin >= 0) base.indexOf(END, begin) else -1
        val merged = if (begin >= 0 && end > begin) {
            base.substring(0, begin) + render.block + base.substring(end + END.length)
        } else if (begin >= 0) {
            // 只有开始标记没有结束标记：视为残档，从标记处整体替换，避免叠出两个块。
            base.substring(0, begin) + render.block
        } else {
            val head = base.trimEnd()
            if (head.isEmpty()) render.block else "$head\n\n${render.block}"
        }
        val normalized = merged.trimEnd() + "\n"
        val warnings = render.warnings.toMutableList()
        val size = normalized.toByteArray(Charsets.UTF_8).size
        if (size > maxBytes) warnings += "设定文档 ${size}B 超过上限 ${maxBytes}B，请精简后重试"
        return MergeResult(normalized, warnings)
    }

    fun renderBlock(card: CharacterCardV3, maxBytes: Int = DEFAULT_MAX_BYTES): RenderResult {
        val warnings = mutableListOf<String>()
        val data = card.data
        val sections = mutableListOf(
            Field("name", "角色", listOf(data.name, data.nickname.takeIf { it.isNotBlank() }?.let { "（昵称：$it）" }.orEmpty())),
            Field("description", "描述", listOf(data.description)),
            Field("personality", "性格", listOf(data.personality)),
            Field("scenario", "场景", listOf(data.scenario)),
            Field("mes_example", "示例对话", listOf(data.mesExample)),
            Field("system_prompt", "系统指令", listOf(data.systemPrompt)),
            Field("post_history_instructions", "后置指令", listOf(data.postHistoryInstructions)),
            Field("first_mes", "开场白", listOf(data.firstMes)),
            Field("alternate_greetings", "备用开场白", data.alternateGreetings.mapIndexed { index, text -> "${index + 1}. $text" }),
            Field("tags", "标签", listOf(data.tags.joinToString("、"))),
        ).filter { field -> field.lines.any { it.isNotBlank() } }.toMutableList()

        if (data.characterBook != null) warnings += "世界书只保存在侧车，未写入设定文档"
        if (data.creatorNotes.isNotBlank()) warnings += "creator_notes 未写入设定文档（导出时从侧车恢复）"

        // 超预算时按「信息密度」从低到高裁剪。
        val dropOrder = listOf("tags", "alternate_greetings", "mes_example", "scenario", "post_history_instructions", "first_mes")
        var block = build(sections)
        for (key in dropOrder) {
            if (block.toByteArray(Charsets.UTF_8).size <= maxBytes) break
            val target = sections.firstOrNull { it.key == key } ?: continue
            if (sections.remove(target)) {
                warnings += "已省略「${target.title}」（设定文档超过 ${maxBytes}B）"
                block = build(sections)
            }
        }
        if (block.toByteArray(Charsets.UTF_8).size > maxBytes) {
            val description = sections.firstOrNull { it.key == "description" }
            if (description != null) {
                val budget = maxBytes - block.toByteArray(Charsets.UTF_8).size + description.render().toByteArray(Charsets.UTF_8).size - 64
                if (budget > 0) {
                    val trimmed = description.lines.joinToString("\n").take(budget.coerceAtLeast(0) / 3)
                    sections[sections.indexOf(description)] = description.copy(lines = listOf(trimmed + "…"))
                    warnings += "「描述」已截断以适配设定文档上限"
                    block = build(sections)
                }
            }
        }
        return RenderResult(block, warnings)
    }

    /** 从设定文档反解出卡字段；没有标记返回 null。 */
    fun extractFromDoc(doc: String?): CharacterCardData? {
        val text = doc.orEmpty()
        val begin = text.indexOf(BEGIN)
        if (begin < 0) return null
        val end = text.indexOf(END, begin)
        if (end < begin) return null
        val body = text.substring(begin + BEGIN.length, end)
        val fields = LinkedHashMap<String, MutableList<String>>()
        var current: String? = null
        body.lineSequence().forEach { raw ->
            val line = raw.trimEnd()
            val trimmed = line.trim()
            if (trimmed.startsWith(FIELD_PREFIX) && trimmed.endsWith(FIELD_SUFFIX)) {
                current = trimmed.removePrefix(FIELD_PREFIX).removeSuffix(FIELD_SUFFIX)
                fields.getOrPut(current!!) { mutableListOf() }
                return@forEach
            }
            if (trimmed.startsWith("## ")) return@forEach
            if (current != null) fields.getValue(current!!) += line
        }
        fun value(key: String): String = fields[key]?.joinToString("\n")?.trim().orEmpty()
        val greetings = fields["alternate_greetings"].orEmpty()
            .mapNotNull { line ->
                val trimmed = line.trim()
                val dot = trimmed.indexOf(". ")
                if (dot in 1..3) trimmed.substring(dot + 2) else trimmed.takeIf { it.isNotBlank() }
            }
        return CharacterCardData(
            name = value("name").lineSequence().firstOrNull()?.substringBefore("（昵称")?.trim().orEmpty(),
            description = value("description"),
            personality = value("personality"),
            scenario = value("scenario"),
            mesExample = value("mes_example"),
            systemPrompt = value("system_prompt"),
            postHistoryInstructions = value("post_history_instructions"),
            firstMes = value("first_mes"),
            alternateGreetings = greetings,
            tags = value("tags").split("、").map { it.trim() }.filter { it.isNotEmpty() },
        )
    }

    private fun build(sections: List<Field>): String = buildString {
        appendLine(BEGIN)
        appendLine("> 由角色卡导入生成，标记之间的内容会在下次导入时整体替换。")
        sections.forEach { field ->
            appendLine()
            appendLine("$FIELD_PREFIX${field.key}$FIELD_SUFFIX")
            appendLine("## ${field.title}")
            val text = field.lines.joinToString("\n").trim()
            if (text.isNotEmpty()) appendLine(text)
        }
        appendLine()
        append(END)
        appendLine()
    }

    private data class Field(val key: String, val title: String, val lines: List<String>) {
        fun render(): String = "$FIELD_PREFIX$key$FIELD_SUFFIX\n## $title\n${lines.joinToString("\n").trim()}\n"
    }
}