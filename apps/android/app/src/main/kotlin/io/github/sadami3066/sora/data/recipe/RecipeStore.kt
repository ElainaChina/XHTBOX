package io.github.sadami3066.sora.data.recipe

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** 配方类型：指令型 / 判断型 / 后台型（F6-03 / M3）。 */
enum class RecipeKind(val wire: String) {
    Instruction("instruction"),
    Judgement("judgement"),
    Background("background"),
    ;

    companion object {
        fun fromWire(value: String?): RecipeKind =
            RecipeKind.entries.firstOrNull { it.wire == value } ?: Instruction
    }
}

enum class RecipeStatus(val wire: String) {
    Proposed("proposed"),
    Approved("approved"),
    ;

    companion object {
        fun fromWire(value: String?): RecipeStatus =
            RecipeStatus.entries.firstOrNull { it.wire == value } ?: Proposed
    }
}

@Serializable
data class RecipeSpec(
    val id: String,
    val name: String,
    val description: String = "",
    /** 类型用 wire 字符串存盘，避免枚举改名破坏旧数据。 */
    val kind: String = RecipeKind.Instruction.wire,
    val status: String = RecipeStatus.Proposed.wire,
    val body: String = "",
    val keywords: List<String> = emptyList(),
    val auto: Boolean = false,
    val cron: String? = null,
    val tools: List<String> = emptyList(),
) {
    val recipeKind: RecipeKind get() = RecipeKind.fromWire(kind)
    val recipeStatus: RecipeStatus get() = RecipeStatus.fromWire(status)
    val slug: String get() = id.lowercase().replace(Regex("[^a-z0-9_-]"), "-").trim('-').take(48).ifBlank { "recipe" }
}

/**
 * 配方落盘（F6-03 / M3）。
 *
 * 落点必须是 `<bot cwd>/.agents/skills/<slug>/SKILL.md`：`SkillCatalog` 只扫描
 * `<agentDir>/skills`、`<cwd>/.pi|.agents|.claude/skills` 与跨 harness 家目录，
 * 工作区根目录的 `SKILL.md` 永远不会被发现。
 *
 * 触发条件、权限、状态放同目录 `recipe.json` 侧车，不塞进 frontmatter：
 * frontmatter 只写 `name` / `description`，保持与通用技能格式兼容。
 */
class RecipeStore(private val json: Json = Json { prettyPrint = true; ignoreUnknownKeys = true }) {

    fun skillFile(cwd: String, id: String): File =
        File(File(File(File(cwd), SKILLS_DIR), RecipeSpec(id = id, name = id).slug), SKILL_FILE)

    suspend fun list(cwd: String): List<RecipeSpec> = withContext(Dispatchers.IO) {
        val root = File(File(cwd), SKILLS_DIR)
        root.listFiles { file -> file.isDirectory }
            .orEmpty()
            .mapNotNull { dir -> dir.listFiles { file -> file.name == SIDECAR }?.firstOrNull() }
            .mapNotNull { file -> runCatching { json.decodeFromString<RecipeSpec>(file.readText(Charsets.UTF_8)) }.getOrNull() }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun save(cwd: String, spec: RecipeSpec): Boolean = withContext(Dispatchers.IO) {
        if (spec.id.isBlank() || spec.name.isBlank()) return@withContext false
        val dir = skillFile(cwd, spec.id).parentFile ?: return@withContext false
        dir.mkdirs()
        runCatching {
            File(dir, SKILL_FILE).writeText(renderSkill(spec), Charsets.UTF_8)
            File(dir, SIDECAR).writeText(json.encodeToString(RecipeSpec.serializer(), spec), Charsets.UTF_8)
        }.isSuccess
    }

    suspend fun delete(cwd: String, id: String): Boolean = withContext(Dispatchers.IO) {
        val dir = skillFile(cwd, id).parentFile ?: return@withContext false
        runCatching { dir.deleteRecursively() }.getOrDefault(false)
    }

    fun renderSkill(spec: RecipeSpec): String = buildString {
        appendLine("---")
        appendLine("name: ${spec.slug}")
        appendLine("description: ${spec.description.ifBlank { spec.name }.replace("\n", " ").take(180)}")
        appendLine("---")
        appendLine()
        appendLine("# ${spec.name}")
        appendLine()
        appendLine(spec.body.trim())
        if (spec.keywords.isNotEmpty()) {
            appendLine()
            appendLine("触发暗号：${spec.keywords.joinToString("、")}")
        }
        if (spec.recipeKind == RecipeKind.Background) {
            appendLine()
            appendLine("后台执行：${spec.cron ?: "按计划"}")
        }
    }

    companion object {
        const val SKILLS_DIR = ".agents/skills"
        const val SKILL_FILE = "SKILL.md"
        const val SIDECAR = "recipe.json"
    }
}