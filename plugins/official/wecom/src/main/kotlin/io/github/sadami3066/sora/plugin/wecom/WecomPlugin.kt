package io.github.sadami3066.sora.plugin.wecom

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
import io.github.sadami3066.sora.plugin.api.assetIcon
import io.github.sadami3066.sora.plugin.api.available
import io.github.sadami3066.sora.plugin.api.contributions
import io.github.sadami3066.sora.plugin.api.pluginPage
import io.github.sadami3066.sora.plugin.api.pluginSkill
import io.github.sadami3066.sora.plugin.api.promptSection
import io.github.sadami3066.sora.plugin.api.unavailable
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class WecomPlugin : SoraPlugin {
    @Volatile
    private var lastStatus: WecomStatus? = null

    internal fun updateStatus(status: WecomStatus) {
        lastStatus = status
    }

    override suspend fun availability(host: PluginHost): PluginAvailability =
        if (linuxAvailable(host)) {
            available()
        } else {
            unavailable(host.text(WecomTexts.unavailableLinux))
        }

    override suspend fun onEnable(host: PluginHost) {
        lastStatus = WecomStatusStore(host).read()
    }

    override suspend fun uninstall(host: PluginHost) {
        if (linuxAvailable(host)) {
            withContext(NonCancellable) {
                runCatching { host.linux().exec(WecomCli.uninstallCommand(), timeoutMs = UNINSTALL_TIMEOUT_MS) }
            }
        }
        WecomStatusStore(host).clear()
        runCatching { WecomReleaseStore(host).clear() }
        runCatching {
            host.files().workspaceDir?.let { host.files().delete(WecomCli.qrFile(it).absolutePath) }
        }
        runCatching { host.files().delete(CLI_STAGING_DIR) }
    }

    override fun contributions(host: PluginHost): Contributions = contributions(
        hooks = object : PluginHooks {
            override suspend fun notificationAction(event: NotificationActionEvent) {
                if (event.actionId == WecomTexts.ACTION_OPEN_PAGE) host.ui().openPage(PAGE_ID)
            }
        },
    )

    override fun skills(host: PluginHost): List<PluginSkill> {
        val workspace = runCatching { host.files().workspaceDir }.getOrNull() ?: host.dataDir.absolutePath
        val markdown = SKILL_MARKDOWN.replace(DOWNLOAD_DIRECTORY_PLACEHOLDER, File(workspace, "tmp").absolutePath)
        return listOf(pluginSkill(SKILL_ID, markdown))
    }

    override fun promptSections(host: PluginHost): List<PromptSection> = listOf(
        promptSection(
            SECTION_ID,
            lastStatus?.let { status -> wecomPromptBody(status) { zh, en -> host.t(zh, en) } }
                ?: host.text(WecomTexts.statusLoading),
        ),
    )

    override fun ui(host: PluginHost): PluginUiContributions = object : PluginUiContributions {
        override val bindings = emptyList<Nothing>()

        override val pages: List<PluginPage> = listOf(
            pluginPage(
                id = PAGE_ID,
                title = WecomTexts.pageTitle,
                icon = assetIcon(ICON_ASSET),
                content = { WecomPage(this@WecomPlugin, host) },
            ),
        )
    }

    private fun linuxAvailable(host: PluginHost): Boolean =
        runCatching { host.linux().available }.getOrDefault(false)

    private companion object {
        const val SKILL_ID = WECOM_SKILL_ID
        const val SECTION_ID = "wecom_prompt"
        const val PAGE_ID = "main"
        const val ICON_ASSET = "icon.png"
        const val CLI_STAGING_DIR = "cli-staging"
        const val DOWNLOAD_DIRECTORY_PLACEHOLDER = "<download-directory>"
        const val UNINSTALL_TIMEOUT_MS = 60_000L

        val SKILL_MARKDOWN = """
            ---
            name: sora-wecom
            description: 企业微信 CLI 用法速查：消息、邮件、文档、在线表格、智能表格、日程、会议、待办、微盘与通讯录；当用户提到企业微信、WeCom、企微、发消息、文档、日程或待办时使用。
            ---

            # 企业微信 CLI

            Sora 已安装官方 `wecom-cli`，在 bash 中直接运行。每次执行一条普通 CLI 调用，stdout 是 JSON；自己读取字段作答，先给结论与下一步，不要贴原始 JSON。

            高频读取：`wecom-cli chat groups list`、`wecom-cli chat messages list`、`wecom-cli doc search`、`wecom-cli doc contents get`、`wecom-cli calendar schedules list`、`wecom-cli todo list`、`wecom-cli contact users search`。

            - 未授权或登录失效：请用户到插件页重新登录，不要反复重试。
            - 权限不足：按错误文本说明缺少什么权限，不要绕开。
            - 其他错误：按 CLI 的错误文本如实说明，不要猜测。

            - 先确认命令与参数：`wecom-cli --help`、`wecom-cli <service> --help`；需要文档或 schema 时加 `--doc` / `--schema`。
            - 时间参数格式 `YYYY-MM-DD HH:MM:SS`；chat 只支持最近 7 天，日程默认查询未来 30 天。
            - 服务目录在线获取，需要已授权与网络。
            - 已授权范围内直接执行；超出授权的发送、修改、删除等操作先询问；支持时可用 `--dry-run` 预览。发送、修改、删除的确认纪律不变。
            - 请求体可用命名参数、`--json '<JSON>'` 或 `--set path=value` 组合给出。
            - 发消息前先 `wecom-cli chat groups list` 取本次返回的 `chat_id`；给授权人发消息可用 `wecom-cli identity whoami` 的 ID 作为 chat_id。
            - 发送图片、文件、语音或视频前，先经 `wecom-cli media` 上传拿到 `media_id`。
            - 拉取更多结果时按返回的 `next_cursor` 继续查询；下载文件用 `--output-dir <download-directory>` 落到工作区，再按当前运行支持的交付方式返回文件绝对路径。
        """.trimIndent()
    }
}

internal const val WECOM_SKILL_ID = "sora-wecom"

internal fun wecomPromptBody(
    status: WecomStatus,
    text: (zh: String, en: String) -> String,
): String = if (status.authorized) {
    val botId = status.botId?.takeIf { it.isNotBlank() }
    val botZh = botId?.let { "（Bot ID：$it）" }.orEmpty()
    val botEn = botId?.let { " (Bot ID: $it)" }.orEmpty()
    text(
        "企业微信插件已连接$botZh。每条 wecom-cli 命令输出 JSON，读取字段作答；先给结论与下一步，不贴原始 JSON。" +
            "发送、修改、删除前先确认，支持时用 --dry-run 预览。",
        "The WeCom plugin is connected$botEn. Each wecom-cli command returns JSON; read the fields you need, " +
            "lead with the result and next step, and don't paste raw JSON. Confirm before sending, updating or " +
            "deleting, and preview with --dry-run when supported.",
    )
} else {
    if (status.installed) {
        text(
            "企业微信插件已安装，但尚未连接；需要用户在插件页扫码授权。",
            "The WeCom plugin is installed but not connected; the user needs to scan and authorize on the plugin page.",
        )
    } else {
        text(
            "企业微信插件当前不可用：组件尚未安装，需要用户在插件页安装。",
            "The WeCom plugin is unavailable: the component isn't installed; the user needs to install it on the plugin page.",
        )
    }
}
