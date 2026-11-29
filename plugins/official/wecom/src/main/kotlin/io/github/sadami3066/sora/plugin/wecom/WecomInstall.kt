package io.github.sadami3066.sora.plugin.wecom

import io.github.sadami3066.sora.plugin.api.LinuxService
import io.github.sadami3066.sora.plugin.api.NetworkService
import io.github.sadami3066.sora.plugin.api.PluginHost
import io.github.sadami3066.sora.plugin.cli.update.CliInstallEvent
import io.github.sadami3066.sora.plugin.cli.update.CliInstallMessages
import io.github.sadami3066.sora.plugin.cli.update.CliInstallPlan
import io.github.sadami3066.sora.plugin.cli.update.CliInstallRunner
import io.github.sadami3066.sora.plugin.cli.update.CliInstallTimeouts
import io.github.sadami3066.sora.plugin.cli.update.CliRelease
import java.io.File

internal object WecomInstall {
    private val runner = CliInstallRunner(
        CliInstallPlan(
            binaryExistsCommand = "if [ -x ${WecomCli.INSTALL_PATH} ]; then echo yes; else echo no; fi",
            extractCommand = { archiveName -> WecomCli.extractCommand(archiveName) },
            installCommand = WecomCli.installCommand(),
            restoreCommand = { hadBinary -> WecomCli.restoreCommand(hadBinary) },
            parseVersion = WecomCli::parseVersion,
            timeouts = CliInstallTimeouts(
                binaryCheckMs = VERSION_TIMEOUT_MS,
                extractMs = EXTRACT_TIMEOUT_MS,
                installMs = INSTALL_TIMEOUT_MS,
                cleanupMs = CLEANUP_TIMEOUT_MS,
            ),
        ),
    )

    suspend fun run(
        host: PluginHost,
        linux: LinuxService,
        network: NetworkService,
        release: CliRelease,
        onEvent: (CliInstallEvent) -> Unit,
    ) {
        val messages = object : CliInstallMessages {
            override fun downloadFailed(cause: Throwable?): String {
                if (cause?.message == "sha512 mismatch") return host.text(WecomTexts.errorIntegrityMismatch)
                runCatching { host.logs().warn("wecom install download failed: ${cause?.message?.takeLast(300).orEmpty()}") }
                return host.text(WecomTexts.errorDownload)
            }

            override fun versionMismatch(output: String): String {
                runCatching { host.logs().warn("wecom install version mismatch: ${output.takeLast(300)}") }
                return host.text(WecomTexts.errorVersion)
            }

            override fun installFailed(output: String): String {
                runCatching { host.logs().warn("wecom install failed: ${output.takeLast(300)}") }
                return host.text(WecomTexts.errorInstall)
            }
        }
        runner.run(
            linux = linux,
            network = network,
            stagingDir = File(host.dataDir, STAGING_DIR),
            release = release,
            messages = messages,
            onEvent = onEvent,
        )
    }

    private const val STAGING_DIR = "cli-staging"
    private const val VERSION_TIMEOUT_MS = 20_000L
    private const val EXTRACT_TIMEOUT_MS = 120_000L
    private const val INSTALL_TIMEOUT_MS = 120_000L
    private const val CLEANUP_TIMEOUT_MS = 30_000L
}
