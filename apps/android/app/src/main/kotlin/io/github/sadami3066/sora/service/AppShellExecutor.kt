package io.github.sadami3066.sora.service

import io.github.sadami3066.sora.sdk.ai.RunSignal
import io.github.sadami3066.sora.runtime.CommandResult
import io.github.sadami3066.sora.runtime.DetailedShellExecutor
import io.github.sadami3066.sora.shell.LinuxExecutor
import io.github.sadami3066.sora.shell.LinuxShellExecutor

class AppShellExecutor(executor: LinuxExecutor) : DetailedShellExecutor {
    private val delegate = LinuxShellExecutor(executor)

    override suspend fun runDetailed(command: String, timeoutSeconds: Long?, signal: RunSignal?): CommandResult {
        val result = delegate.runDetailed(command, timeoutSeconds, signal)
        return CommandResult(result.output, result.exitCode, result.timedOut, result.truncated, result.fullOutputPath)
    }
}
