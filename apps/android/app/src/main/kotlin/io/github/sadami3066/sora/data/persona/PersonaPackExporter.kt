package io.github.sadami3066.sora.data.persona

import io.github.sadami3066.sora.data.SkillRepository
import io.github.sadami3066.sora.data.WorkspaceToolPolicyStore
import io.github.sadami3066.sora.plugin.manager.PluginManagerFacade
import io.github.sadami3066.sora.runtime.AtomicFileIo
import io.github.sadami3066.sora.runtime.McpConfigStore
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.memory.MemoryStore
import io.github.sadami3066.sora.runtime.persona.PersonaCapabilitySlots
import io.github.sadami3066.sora.runtime.persona.PersonaPackCodec
import io.github.sadami3066.sora.runtime.persona.PersonaPackValidator
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * M1 人格包导出（F5-02a）：收集当前 Bot 投影 → PersonaPackCodec 生成 persona/v1 zip。
 * 生成后先做结构自检（校验不过即失败），再写入 cacheDir/export 供 FileProvider 分享。
 * 密钥/凭据从不进入投影输入（secrets/ 域永不导出）。
 */
class PersonaPackExporter(
    private val memory: MemoryStore,
    private val workspaceToolPolicies: WorkspaceToolPolicyStore,
    private val skillRepository: SkillRepository,
    private val pluginManager: PluginManagerFacade,
    private val mcpConfigStore: McpConfigStore,
    private val botStateStore: BotStateStore,
) {

    /**
     * 导出 [workspace] 的 persona/v1 人格包到 [outputDir]，返回生成的 zip 文件。
     * 任一步失败抛出异常（由调用方记 AppLog 并提示用户）。
     */
    suspend fun export(workspace: RuntimeWorkspace, outputDir: File): File = withContext(Dispatchers.IO) {
        val policy = workspaceToolPolicies.policyForCwd(workspace.cwd).let { stored ->
            if (workspace.isHome) stored.copy(allCapabilities = true) else stored
        }
        val installedSkills = runCatching { skillRepository.list().getOrNull().orEmpty() }
            .getOrDefault(emptyList())
            .mapTo(mutableSetOf()) { it.name }
        val installedPlugins = pluginManager.state.value.plugins
            .filter { it.enabled }
            .mapTo(mutableSetOf()) { it.id }
        val installedMcp = runCatching { mcpConfigStore.load().servers.keys }.getOrDefault(emptySet())
        val botState = botStateStore.read(workspace.id)

        val source = PersonaPackCodec.BotSource(
            name = workspace.name,
            intro = workspace.intro?.trim()?.takeIf { it.isNotEmpty() },
            defaultModel = workspace.defaultModel,
            capabilities = PersonaCapabilitySlots(
                plugins = policy.enabledPlugins(installedPlugins).sorted(),
                mcpServers = policy.enabledMcpServers(installedMcp).sorted(),
                screenTools = policy.screenTools,
                browserTools = policy.effectiveBrowserTools(),
                memoryDispatch = policy.effectiveMemoryDispatch(isHome = workspace.isHome),
                memoryScope = policy.effectiveMemoryScope().wire,
            ),
            enabledSkills = policy.enabledSkills(installedSkills),
            avatarFile = workspace.avatar
                ?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.isFile },
            mood = botState.mood,
            preferences = botState.preferences,
        )

        val pack = PersonaPackCodec.project(source, memory)
        val bytes = PersonaPackCodec.packToBytes(pack)
        // 出包前结构自查：PERSONAL 域过滤或 schema 出错时宁可失败也不产出坏包
        val validation = PersonaPackValidator.validateZip(bytes)
        check(validation.ok) {
            "persona pack self validation failed: ${validation.firstFailure?.location} ${validation.firstFailure?.message}"
        }

        outputDir.mkdirs()
        val file = File(outputDir, exportFileName(workspace.name))
        if (file.exists() && !file.delete()) {
            throw IllegalStateException("cannot overwrite previous persona pack: ${file.name}")
        }
        AtomicFileIo.writeBytesAtomicallySync(file, bytes)
        file
    }

    private fun exportFileName(botName: String): String {
        val safe = botName.trim()
            .map { char -> if (char.isLetterOrDigit() || char == '-' || char == '_') char else '-' }
            .joinToString("")
            .trim('-')
            .take(24)
            .ifEmpty { "bot" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return "persona-$safe-$stamp.zip"
    }
}
