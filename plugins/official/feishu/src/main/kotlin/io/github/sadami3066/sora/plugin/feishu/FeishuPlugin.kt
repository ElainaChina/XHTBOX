package io.github.sadami3066.sora.plugin.feishu

import io.github.sadami3066.sora.plugin.api.Contributions
import io.github.sadami3066.sora.plugin.api.SoraPlugin
import io.github.sadami3066.sora.plugin.api.NotificationActionEvent
import io.github.sadami3066.sora.plugin.api.PluginAvailability
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.api.PluginHooks
import io.github.sadami3066.sora.plugin.api.PluginPage
import io.github.sadami3066.sora.plugin.api.PluginSkill
import io.github.sadami3066.sora.plugin.api.PluginUiContributions
import io.github.sadami3066.sora.plugin.api.PromptSection
import io.github.sadami3066.sora.plugin.api.SlotBinding
import io.github.sadami3066.sora.plugin.api.assetIcon
import io.github.sadami3066.sora.plugin.api.available
import io.github.sadami3066.sora.plugin.api.contributions
import io.github.sadami3066.sora.plugin.api.pluginPage
import io.github.sadami3066.sora.plugin.api.pluginSkill
import io.github.sadami3066.sora.plugin.api.promptSection
import io.github.sadami3066.sora.plugin.api.unavailable
import java.io.File
import kotlinx.coroutines.launch

class FeishuPlugin : SoraPlugin {
    private val runtime = FeishuRuntime()

    override suspend fun availability(host: PluginHost): PluginAvailability {
        val linux = runCatching { host.linux() }.getOrNull()
        return if (linux != null && linux.available) {
            available()
        } else {
            unavailable(host.text(UNAVAILABLE_LINUX))
        }
    }

    override suspend fun onEnable(host: PluginHost) {
        host.scope.launch { runtime.refresh(host) }
    }

    override suspend fun onDisable(host: PluginHost) = Unit

    override suspend fun onUpgrade(host: PluginHost, fromVersion: String) {
        host.scope.launch { runtime.refresh(host) }
    }

    override suspend fun uninstall(host: PluginHost) {
        runCatching {
            val linux = host.linux()
            if (linux.available) linux.exec(FeishuCli.uninstallCommand(), timeoutMs = UNINSTALL_TIMEOUT_MS)
        }
        runtime.reset(host)
        runCatching { host.settings().clear() }
    }

    override suspend fun close() = Unit

    override fun contributions(host: PluginHost): Contributions = contributions(
        hooks = object : PluginHooks {
            override suspend fun notificationAction(event: NotificationActionEvent) {
                if (event.actionId == ACTION_OPEN_PAGE) host.ui().openPage(FEISHU_PAGE_ID)
            }
        },
    )

    override fun skills(host: PluginHost): List<PluginSkill> = listOf(
        pluginSkill(
            id = FEISHU_SKILL_ID,
            markdown = SKILL_MARKDOWN.replace("<download-directory>", downloadDirectory(host)),
        ),
    )

    override fun promptSections(host: PluginHost): List<PromptSection> = listOf(
        promptSection(FEISHU_SECTION_ID, promptBody(host)),
    )

    override fun ui(host: PluginHost): PluginUiContributions = object : PluginUiContributions {
        override val bindings: List<SlotBinding> = emptyList()

        override val pages: List<PluginPage> = listOf(
            pluginPage(
                id = FEISHU_PAGE_ID,
                title = literal("飞书", "Feishu"),
                icon = assetIcon(FEISHU_ICON_ASSET),
                content = { FeishuPage(host = host, runtime = runtime) },
            ),
        )
    }

    private fun promptBody(host: PluginHost): String {
        val linuxAvailable = runCatching { host.linux().available }.getOrDefault(false)
        return feishuPromptBody(linuxAvailable, runtime.currentSnapshot()) { zh, en -> host.t(zh, en) }
    }

    private fun downloadDirectory(host: PluginHost): String {
        val workspace = runCatching { host.files().workspaceDir }.getOrNull()
        val base = workspace?.takeIf { it.isNotBlank() }?.let(::File) ?: host.dataDir
        return File(base, "tmp").absolutePath
    }
}

internal fun feishuPromptBody(
    linuxAvailable: Boolean,
    snapshot: FeishuSnapshot?,
    text: (zh: String, en: String) -> String,
): String = when {
    !linuxAvailable -> text(
        "飞书插件当前不可用：需要 arm64 设备并已安装、启用 Linux 运行环境。",
        "Feishu is unavailable: an arm64 device with the Linux environment installed and enabled is required.",
    )

    snapshot == null -> text(
        "飞书插件状态尚未加载完成。",
        "The Feishu plugin status is still loading.",
    )

    snapshot.installedVersion == null -> text(
        "飞书组件尚未安装，需要用户在插件页安装。",
        "The Feishu component isn't installed; the user needs to install it on the plugin page.",
    )

    !snapshot.connected -> text(
        "飞书组件已安装（v${snapshot.installedVersion}），但尚未连接，需要用户在插件页登录。",
        "The Feishu component (v${snapshot.installedVersion}) is installed but not connected; " +
            "the user needs to sign in on the plugin page.",
    )

    else -> {
        val account = snapshot.account?.takeIf { it.isNotBlank() }
        val who = account ?: text("当前账号", "the current account")
        text(
            "飞书插件已连接为 $who。命令用法见 sora-feishu 技能；读取类命令直接执行，命令输出 JSON，" +
                "自己读字段回答，不要把原始 JSON 贴给用户；发送、修改、删除前先确认。",
            "Feishu is connected as $who. See the sora-feishu skill for command usage; run read-only commands " +
                "directly, read the JSON fields yourself and never paste raw JSON to the user; " +
                "confirm before sending, updating or deleting.",
        )
    }
}
