package io.github.sadami3066.sora.host

import io.github.sadami3066.sora.runtime.host.StreamingShellExecutor
import io.github.sadami3066.sora.runtime.host.StreamingShellResult
import io.github.sadami3066.sora.shell.LinuxResult

internal class LinuxStreamingShellExecutor(
    private val executeStreaming: suspend (
        command: String,
        timeoutMillis: Long,
        onOutputLine: (String) -> Unit,
    ) -> LinuxResult,
) : StreamingShellExecutor {
    override suspend fun execute(
        command: String,
        timeoutMillis: Long,
        onOutputLine: (String) -> Unit,
    ): StreamingShellResult {
        val result = executeStreaming(command, timeoutMillis, onOutputLine)
        return StreamingShellResult(
            exitCode = result.exitCode,
            output = result.output,
            truncated = result.truncated,
            timedOut = result.timedOut,
            durationMillis = result.durationMillis,
            fullOutputPath = result.fullOutputPath,
        )
    }
}
