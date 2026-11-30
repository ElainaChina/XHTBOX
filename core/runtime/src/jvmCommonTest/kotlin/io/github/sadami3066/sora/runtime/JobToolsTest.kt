package io.github.sadami3066.sora.runtime

import io.github.sadami3066.sora.sdk.agent.AgentToolResult
import io.github.sadami3066.sora.sdk.ai.TextContent
import io.github.sadami3066.sora.sdk.coding.tools.ShellExecutor
import io.github.sadami3066.sora.sdk.coding.tools.ShellResult
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JobToolsTest {
    private fun AgentToolResult.text(): String =
        content.filterIsInstance<TextContent>().joinToString("") { it.text }

    @Test
    fun bashBackgroundStartAndJobManageWorkEndToEnd() = runTest {
        val dir = Files.createTempDirectory("job-tools-test").toFile()
        try {
            val largeOutput = (1..2_200).joinToString("\n") { "L$it" }
            val runner = BackgroundCommandRunner { _, sink ->
                sink(largeOutput)
                0
            }
            val registry = JobRegistry(
                backgroundScope,
                runner,
                notifier = { _, _, _ -> },
                directory = dir,
            )
            val binding = SessionBinding().apply {
                bind(BoundSession("s-job", null, dir.absolutePath))
            }
            val bashTool = soraBashTool(
                shellExecutor = object : ShellExecutor {
                    override suspend fun run(
                        command: String,
                        timeoutSeconds: Long?,
                        signal: io.github.sadami3066.sora.sdk.ai.RunSignal?,
                    ): ShellResult = ShellResult("", 0)
                },
                defaultCwd = dir.absolutePath,
                backgroundStarter = { command, label, cwd ->
                    registry.start(binding.current()!!.sessionId, command, label, cwd)
                },
            )
            val jobTool = jobTools(binding, registry).single()

            val started = bashTool.execute(
                "b1",
                buildJsonObject {
                    put("command", "emit large log")
                    put("description", "Emit large log in background")
                    put("run_in_background", true)
                    put("label", "biglog")
                },
                null,
                null,
            )
            assertNull(started.isError)
            assertTrue(started.text().contains("Use job(action=output"))
            val jobId = Regex("job ([^.\\s]+)").find(started.text())!!.groupValues[1]

            runCurrent()

            val listed = jobTool.execute("j2", buildJsonObject { put("action", "list") }, null, null)
            assertNull(listed.isError)
            assertTrue(listed.text().contains("biglog"))

            val output = jobTool.execute(
                "j3",
                buildJsonObject { put("action", "output"); put("jobId", jobId) },
                null,
                null,
            )
            assertNull(output.isError)
            val text = output.text()
            assertTrue(text.contains("[output truncated to the last"))
            assertTrue(text.contains("L2200"))
            assertTrue(!text.contains("\nL1\n") && !text.startsWith("L1\n"))
            assertTrue(text.contains("[status: done exit=0]"))
            assertTrue(text.contains("[full log:"))
            assertTrue(text.encodeToByteArray().size <= 55 * 1024)

            val killAfterDone = jobTool.execute(
                "j4",
                buildJsonObject { put("action", "kill"); put("jobId", jobId) },
                null,
                null,
            )
            assertNull(killAfterDone.isError)
            assertTrue(killAfterDone.text().contains("already finished"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun legacyJobStartActionRedirectsToBash() = runTest {
        val registry = JobRegistry(backgroundScope, BackgroundCommandRunner { _, _ -> 0 }, notifier = { _, _, _ -> })
        val binding = SessionBinding().apply { bind(BoundSession("s-job", null, "/tmp")) }
        val jobTool = jobTools(binding, registry).single()

        val result = jobTool.execute(
            "j-legacy",
            buildJsonObject { put("action", "start"); put("command", "echo hi") },
            null,
            null,
        )
        assertEquals(true, result.isError)
        assertTrue(result.text().contains("run_in_background=true"))
    }

    @Test
    fun outputWaitForExitBlocksUntilCompletion() = runTest {
        val exit = CompletableDeferred<Int>()
        lateinit var emit: (String) -> Unit
        val runner = BackgroundCommandRunner { _, sink ->
            emit = sink
            exit.await()
        }
        val registry = JobRegistry(backgroundScope, runner, notifier = { _, _, _ -> })
        val binding = SessionBinding().apply { bind(BoundSession("s-wait", null, "/tmp")) }
        val jobId = registry.start("s-wait", "long build", "build").id!!
        runCurrent()

        val jobTool = jobTools(binding, registry).single()
        val waiter = async {
            jobTool.execute(
                "j-wait",
                buildJsonObject {
                    put("action", "output")
                    put("jobId", jobId)
                    put("wait", true)
                    put("waitForExit", true)
                    put("timeoutMs", 60_000)
                },
                null,
                null,
            )
        }
        runCurrent()
        emit("step 1\n")
        runCurrent()
        assertTrue(!waiter.isCompleted)

        emit("step 2\n")
        exit.complete(0)
        runCurrent()

        val result = waiter.await()
        assertNull(result.isError)
        assertTrue(result.text().contains("step 1"))
        assertTrue(result.text().contains("step 2"))
        assertTrue(result.text().contains("[status: done exit=0]"))
    }
}
