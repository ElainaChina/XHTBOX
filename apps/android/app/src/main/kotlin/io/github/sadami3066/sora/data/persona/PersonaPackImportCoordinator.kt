package io.github.sadami3066.sora.data.persona

import io.github.sadami3066.sora.data.SkillRepository
import io.github.sadami3066.sora.data.WorkspaceToolPolicyStore
import io.github.sadami3066.sora.plugin.manager.PluginManagerFacade
import io.github.sadami3066.sora.runtime.McpConfigStore
import io.github.sadami3066.sora.runtime.MemoryAccessScope
import io.github.sadami3066.sora.runtime.ModelConfig
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.ThinkingLevel
import io.github.sadami3066.sora.runtime.WorkspaceAdmin
import io.github.sadami3066.sora.runtime.memory.MemoryPreferencesStore
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import io.github.sadami3066.sora.runtime.persona.PersonaImportOptions
import io.github.sadami3066.sora.runtime.persona.PersonaImportReport
import io.github.sadami3066.sora.runtime.persona.PersonaPack
import io.github.sadami3066.sora.runtime.persona.PersonaPackCodec
import io.github.sadami3066.sora.runtime.persona.PersonaPackImporter
import io.github.sadami3066.sora.runtime.persona.PersonaPackValidator
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 导入被拒收或导入过程失败：code 稳定，detail 为第一条错误的可读描述。 */
class PersonaPackImportException(
    val code: String,
    val detail: String,
    cause: Throwable? = null,
) : IllegalStateException(detail, cause)

/** 字段级确认开关（计划书 1.11.2 M2 第 2 条）。 */
data class PersonaImportSelections(
    val applyName: Boolean = true,
    val applyPersonality: Boolean = true,
    val applyDefaultModel: Boolean = false,
    val applyCapabilities: Boolean = false,
    val importMemories: Boolean = true,
    val importRelations: Boolean = true,
    val importGrowth: Boolean = true,
)

sealed interface PersonaImportTarget {
    data class NewBot(val name: String) : PersonaImportTarget
    data class ExistingBot(val workspace: RuntimeWorkspace) : PersonaImportTarget
}

data class PersonaImportOutcome(
    val workspaceId: String,
    val workspaceName: String,
    val snapshotName: String?,
    val report: PersonaImportReport,
    val notes: List<String>,
)

/**
 * M2 人格包导入（计划书 1.11.2 M2 第 1、2、3 条）：
 * 先校验后写入 → 并入现有 Bot 时先导出当前快照 → 再写 Bot 字段 / 工具策略 / 记忆。
 * 校验不通过时直接拒收并报第一处错误，任何字段都不落库。
 */
class PersonaPackImportCoordinator(
    private val memory: MemoryStore,
    private val workspaceToolPolicies: WorkspaceToolPolicyStore,
    private val skillRepository: SkillRepository,
    private val pluginManager: PluginManagerFacade,
    private val mcpConfigStore: McpConfigStore,
    private val memoryPreferences: MemoryPreferencesStore,
    private val workspaces: WorkspaceAdmin,
    private val snapshotExporter: PersonaPackExporter,
    private val botStateStore: BotStateStore,
) {

    /** 只读预检：解包 + 结构校验，供向导页展示摘要与错误。 */
    suspend fun preview(file: File): PersonaPack = withContext(Dispatchers.IO) {
        val bytes = runCatching { file.readBytes() }.getOrElse { error ->
            throw PersonaPackImportException(
                "file_unreadable",
                "无法读取所选文件：${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
        val validation = PersonaPackValidator.validateZip(bytes)
        val failure = validation.firstFailure
        if (failure != null) {
            throw PersonaPackImportException(failure.code, "${failure.location}：${failure.message}")
        }
        runCatching { PersonaPackCodec.unpackArchive(bytes).toPack() }.getOrElse { error ->
            throw PersonaPackImportException(
                "decode_failed",
                "人格包解析失败：${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
    }

    /** 写入：快照 → Bot 字段 → 工具策略 → 记忆摄取。 */
    suspend fun apply(
        pack: PersonaPack,
        target: PersonaImportTarget,
        selections: PersonaImportSelections,
        cacheDir: File,
    ): PersonaImportOutcome = withContext(Dispatchers.IO) {
        val notes = mutableListOf<String>()
        var snapshotName: String? = null
        val profileName = if (selections.applyName) pack.persona.name.trim() else ""
        val intro = if (selections.applyPersonality) {
            pack.persona.personality?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val workspace = when (target) {
            is PersonaImportTarget.NewBot -> {
                val name = profileName.ifEmpty { target.name.trim() }
                if (name.isEmpty()) {
                    throw PersonaPackImportException("name_required", "新建 Bot 需要名称")
                }
                workspaces.createWorkspace(
                    name = name,
                    avatar = null,
                    intro = intro,
                )
            }

            is PersonaImportTarget.ExistingBot -> {
                val current = target.workspace
                val snapshot = runCatching {
                    snapshotExporter.export(current, File(cacheDir, "persona-snapshot"))
                }.getOrElse { error ->
                    // 快照失败即中止：没有可回退的现状，不允许往下写
                    throw PersonaPackImportException(
                        "snapshot_failed",
                        "写入前快照导出失败：${error.message ?: error.javaClass.simpleName}",
                        error,
                    )
                }
                if (profileName.isNotEmpty() && profileName != current.name) {
                    workspaces.renameWorkspace(current.id, profileName)
                }
                if (selections.applyPersonality) {
                    workspaces.updateWorkspaceProfile(current.id, current.avatar, intro)
                }
                snapshotName = snapshot.name
                notes += "已导出写入前快照：${snapshot.name}"
                current.copy(
                    name = profileName.ifEmpty { current.name },
                    intro = if (selections.applyPersonality) intro else current.intro,
                )
            }
        }

        if (selections.applyDefaultModel) {
            applyDefaultModel(workspace.id, pack)?.let { notes += it }
        }
        if (selections.applyCapabilities) {
            notes += applyCapabilities(workspace, pack)
        }

        val report = PersonaPackImporter(
            memory = memory,
            budget = memoryPreferences.read().injectionBudget(),
        ).ingest(
            pack = pack,
            options = PersonaImportOptions(
                importMemories = selections.importMemories,
                importRelations = selections.importRelations,
                importGrowth = selections.importGrowth,
            ),
        )
        if (pack.assets.isNotEmpty()) {
            notes += "包内 ${pack.assets.size} 个资产未挂载，M4 资产通道接入后生效"
        }
        // M3：state.json 的心情 / 偏好写入每 Bot 轻量 KV，下一轮对话即注入会话前缀
        val packState = pack.state
        val mood = packState?.mood?.trim()?.takeIf { it.isNotEmpty() }
        val preferences = packState?.preferences.orEmpty().filter { it.isNotBlank() }
        if (mood != null || preferences.isNotEmpty()) {
            botStateStore.write(
                workspace.id,
                BotPersonaState(mood = mood, preferences = preferences),
            )
            notes += "心情与偏好已写入 Bot 状态，下一轮对话起生效"
        }
        if (pack.diaries.isNotEmpty()) {
            notes += "包内 ${pack.diaries.size} 篇日记为只读归档，未进入对话上下文"
        }

        PersonaImportOutcome(
            workspaceId = workspace.id,
            workspaceName = workspace.name,
            snapshotName = snapshotName,
            report = report,
            notes = notes,
        )
    }

    // ── 内部 ─────────────────────────────────────────────────────────

    private suspend fun applyDefaultModel(workspaceId: String, pack: PersonaPack): String? {
        val slot = pack.config?.defaultModel ?: return null
        val level = ThinkingLevel.entries.firstOrNull { it.name == slot.thinkingLevel.uppercase() }
            ?: ThinkingLevel.OFF
        workspaces.updateWorkspaceDefaultModel(
            workspaceId,
            ModelConfig(
                providerId = slot.providerId,
                modelId = slot.modelId,
                thinkingLevel = level,
            ),
        )
        return "默认模型建议已写入：${slot.providerId}/${slot.modelId}"
    }

    private suspend fun applyCapabilities(workspace: RuntimeWorkspace, pack: PersonaPack): String {
        val capabilities = pack.config?.capabilities
        val installedSkills = runCatching { skillRepository.list().getOrNull().orEmpty() }
            .getOrDefault(emptyList())
            .mapTo(mutableSetOf()) { it.name }
        val installedPlugins = pluginManager.state.value.plugins
            .filter { it.enabled }
            .mapTo(mutableSetOf()) { it.id }
        val installedMcp = runCatching { mcpConfigStore.load().servers.keys }.getOrDefault(emptySet())

        val current = workspaceToolPolicies.policyForCwd(workspace.cwd)
        val next = current.copy(
            skills = current.skills + pack.skills.filter { it in installedSkills },
            plugins = current.plugins + capabilities?.plugins.orEmpty().filter { it in installedPlugins },
            mcpServers = current.mcpServers + capabilities?.mcpServers.orEmpty().filter { it in installedMcp },
            screenTools = current.screenTools || capabilities?.screenTools == true,
            browserTools = current.browserTools ?: capabilities?.browserTools,
            memoryScope = current.memoryScope ?: capabilities?.memoryScope
                ?.let { MemoryAccessScope.fromWire(it, current.effectiveMemoryScope()) },
        )
        workspaceToolPolicies.update(workspace.cwd, next)
        return "能力开关建议已合并到当前 Bot（技能 ${pack.skills.size} 项，未安装项自动忽略）"
    }
}
