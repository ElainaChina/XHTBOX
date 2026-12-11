package io.github.sadami3066.sora.data.character

import io.github.sadami3066.sora.data.AgentDocStore
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.WorkspaceAdmin
import io.github.sadami3066.sora.runtime.character.CharacterCardCodec
import io.github.sadami3066.sora.runtime.character.CharacterCardData
import io.github.sadami3066.sora.runtime.character.CharacterCardMapper
import io.github.sadami3066.sora.runtime.character.CharacterCardParseResult
import io.github.sadami3066.sora.runtime.character.CharacterCardPng
import io.github.sadami3066.sora.runtime.character.CharacterCardV3
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 导入结果：成功给出落点工作区与降级提示，失败只给第一处错误。 */
sealed interface CharacterImportResult {
    data class Success(val workspace: RuntimeWorkspace, val warnings: List<String>) : CharacterImportResult

    data class Failure(val message: String) : CharacterImportResult
}

data class CharacterExportResult(val file: File?, val warnings: List<String>, val error: String? = null)

/**
 * CCv3 卡的落盘编排（F6-01 / M1，app 层）。
 *
 * 为什么放在 app 层：人设正文的落点是 `AGENTS.md`（[AgentDocStore]，上限 64 KB，override 优先），
 * 属于 data 层存储；`core/runtime/character` 只提供契约、编解码与映射，不反向依赖 app。
 *
 * 导入顺序固定为「先校验 → 再建 Bot → 最后写文档」；写文档失败会回滚刚建的 Bot，
 * 避免留下一个没有人设的空壳。
 */
class CharacterCardInstaller(
    private val workspaceAdmin: WorkspaceAdmin,
    private val agentDocStore: AgentDocStore,
) {

    suspend fun importCard(
        card: CharacterCardV3,
        avatarPath: String? = null,
        target: RuntimeWorkspace? = null,
        maxBytes: Int = CharacterCardMapper.DEFAULT_MAX_BYTES,
    ): CharacterImportResult = withContext(Dispatchers.IO) {
        val error = CharacterCardCodec.firstError(card)
        if (error != null) return@withContext CharacterImportResult.Failure(error)

        val existingDoc = target?.let { agentDocStore.read(it.cwd)?.content }
        val merge = CharacterCardMapper.applyToDoc(existingDoc, card, maxBytes)
        val docBytes = merge.doc.toByteArray(Charsets.UTF_8).size
        if (docBytes > maxBytes) {
            return@withContext CharacterImportResult.Failure(
                merge.warnings.lastOrNull() ?: "设定文档超过 $maxBytes 字节",
            )
        }

        if (target != null) {
            snapshot(target.cwd, existingDoc)
            if (!agentDocStore.save(target.cwd, merge.doc)) {
                return@withContext CharacterImportResult.Failure("写入设定文档失败")
            }
            writeSidecar(target.cwd, card)
            return@withContext CharacterImportResult.Success(target, merge.warnings)
        }

        val created = runCatching {
            workspaceAdmin.createWorkspace(
                name = card.data.name.take(48),
                avatar = avatarPath,
                intro = introFor(card.data),
            )
        }.getOrElse { failure ->
            return@withContext CharacterImportResult.Failure("创建 Bot 失败：${failure.message}")
        }
        val saved = agentDocStore.save(created.cwd, merge.doc)
        if (!saved) {
            runCatching { workspaceAdmin.deleteWorkspace(created.id) }
            return@withContext CharacterImportResult.Failure("写入设定文档失败，已回滚新建的 Bot")
        }
        writeSidecar(created.cwd, card)
        CharacterImportResult.Success(created, merge.warnings)
    }

    /**
     * 导出：设定文档是正文真相，侧车补回世界书 / 立绘等文档里没有的字段。
     * 传 [avatarPng] 时写成带 `ccv3` 元数据的 PNG；否则只出 JSON。
     */
    suspend fun exportCard(
        workspace: RuntimeWorkspace,
        outputDir: File,
        avatarPng: ByteArray? = null,
    ): CharacterExportResult = withContext(Dispatchers.IO) {
        val doc = agentDocStore.read(workspace.cwd)?.content
        val sidecar = readSidecar(workspace.cwd)
        val docData = if (doc != null) CharacterCardMapper.extractFromDoc(doc) else null
        if (docData == null && sidecar == null) {
            return@withContext CharacterExportResult(null, emptyList(), "当前 Bot 没有角色卡内容")
        }
        val warnings = mutableListOf<String>()
        val base = sidecar ?: CharacterCardV3(data = CharacterCardData())
        val data = base.data.overlay(docData ?: CharacterCardData(name = workspace.name))
        if (doc != null && docData == null) warnings += "设定文档没有卡片标记，正文从侧车恢复"
        if (sidecar == null) warnings += "没有侧车，世界书与立绘不会导出"
        val card = base.copy(data = data)
        val error = CharacterCardCodec.firstError(card)
        if (error != null) return@withContext CharacterExportResult(null, warnings, error)

        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val safe = card.data.name.replace(Regex("[^\\p{L}\\p{N}_-]"), "_").take(24).ifBlank { "character" }
        val file = if (avatarPng != null && CharacterCardPng.isPng(avatarPng)) {
            File(outputDir, "character-$safe-$stamp.png").also {
                it.writeBytes(CharacterCardPng.embedCard(avatarPng, card))
            }
        } else {
            if (avatarPng != null) warnings += "头像不是 PNG，已改出 JSON"
            File(outputDir, "character-$safe-$stamp.json").also {
                it.writeText(CharacterCardCodec.encode(card), Charsets.UTF_8)
            }
        }
        CharacterExportResult(file, warnings)
    }

    private fun snapshot(cwd: String, existing: String?) {
        if (existing.isNullOrBlank()) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = File(File(cwd), SIDECAR_DIR)
        dir.mkdirs()
        runCatching { File(dir, "AGENTS-$stamp.md").writeText(existing, Charsets.UTF_8) }
    }

    private fun writeSidecar(cwd: String, card: CharacterCardV3) {
        val dir = File(File(cwd), SIDECAR_DIR)
        dir.mkdirs()
        runCatching { File(dir, SIDECAR_FILE).writeText(CharacterCardCodec.encode(card), Charsets.UTF_8) }
    }

    private fun readSidecar(cwd: String): CharacterCardV3? {
        val file = File(File(File(cwd), SIDECAR_DIR), SIDECAR_FILE)
        if (!file.isFile) return null
        return when (val parsed = CharacterCardCodec.parse(file.readText(Charsets.UTF_8))) {
            is CharacterCardParseResult.Success -> parsed.card
            is CharacterCardParseResult.Failure -> null
        }
    }

    private fun introFor(data: CharacterCardData): String? {
        val text = data.description.ifBlank { data.personality }.trim()
        if (text.isEmpty()) return null
        return if (text.length <= 120) text else text.take(120) + "…"
    }

    private fun CharacterCardData.overlay(other: CharacterCardData): CharacterCardData = copy(
        name = other.name.ifBlank { name },
        description = other.description.ifBlank { description },
        personality = other.personality.ifBlank { personality },
        scenario = other.scenario.ifBlank { scenario },
        firstMes = other.firstMes.ifBlank { firstMes },
        mesExample = other.mesExample.ifBlank { mesExample },
        systemPrompt = other.systemPrompt.ifBlank { systemPrompt },
        postHistoryInstructions = other.postHistoryInstructions.ifBlank { postHistoryInstructions },
        alternateGreetings = other.alternateGreetings.ifEmpty { alternateGreetings },
        tags = other.tags.ifEmpty { tags },
    )

    private companion object {
        const val SIDECAR_DIR = ".xhtbox"
        const val SIDECAR_FILE = "character-card.json"
    }
}