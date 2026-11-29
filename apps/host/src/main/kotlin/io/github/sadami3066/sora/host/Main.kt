package io.github.sadami3066.sora.host

import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.parse
import io.github.sadami3066.sora.host.cli.CliRuntimeEnv
import io.github.sadami3066.sora.host.cli.SoraRootCommand
import io.github.sadami3066.sora.host.platform.HostPlatform
import io.github.sadami3066.sora.host.platform.HostPlatforms
import java.io.File
import java.io.PrintStream
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    try {
        SoraRootCommand().main(args)
    } catch (err: Throwable) {
        val message = err.message?.takeIf { it.isNotBlank() } ?: err::class.java.simpleName
        System.err.println("Fatal error: $message")
        exitProcess(1)
    }
}

internal fun executeCliForTest(
    args: List<String>,
    homeDir: File,
    out: PrintStream = System.out,
    err: PrintStream = System.err,
    platformFactory: (File?) -> HostPlatform = { HostPlatforms.detect(it) },
) {
    val env = CliRuntimeEnv(
        homeOverride = homeDir,
        out = out,
        err = err,
        platformFactory = platformFactory,
    )
    SoraRootCommand(env).parse(args)
}
