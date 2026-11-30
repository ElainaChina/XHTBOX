package io.github.sadami3066.sora.runtime

import io.github.sadami3066.sora.runtime.superagent.SuperTaskStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DurabilityControlPlaneTest {
    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("sora-durability-test").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun atomicFileIoWritesCleanlyAndQuarantinesCorruptFiles() {
        val target = File(root, "nested/state.json")
        AtomicFileIo.writeTextAtomicallySync(target, """{"v":1}""")
        assertEquals("""{"v":1}""", target.readText(Charsets.UTF_8))

        AtomicFileIo.writeTextAtomicallySync(target, """{"v":2}""")
        assertEquals("""{"v":2}""", target.readText(Charsets.UTF_8))
        val leftoverTmps = target.parentFile.listFiles()?.filter { it.name.contains(".tmp-") }.orEmpty()
        assertTrue(leftoverTmps.isEmpty())

        val quarantined = AtomicFileIo.quarantineCorruptFile(target)
        assertNotNull(quarantined)
        assertFalse(target.exists())
        assertTrue(quarantined!!.isFile)
        assertEquals("""{"v":2}""", quarantined.readText(Charsets.UTF_8))
    }

    @Test
    fun goalServicePersistsArmedGoalsAcrossRestart() = runTest {
        val stateDir = File(root, "goals")
        val first = GoalService(directory = stateDir)
        val created = first.create("s-1", "Ship durability", maxRounds = 5)
        assertNotNull(created)
        assertEquals(listOf("s-1"), first.armedActiveSessionIds())

        val paused = first.create("s-2", "Paused task", maxRounds = 3)
        assertNotNull(paused)
        first.pause("s-2")

        val restarted = GoalService(directory = stateDir)
        assertEquals(GoalPhase.ACTIVE, restarted.goals.value["s-1"]?.goal?.phase)
        assertEquals(GoalPhase.PAUSED, restarted.goals.value["s-2"]?.goal?.phase)
        assertEquals(listOf("s-1"), restarted.armedActiveSessionIds())
    }

    @Test
    fun pendingInputsStoreSurvivesRestartAndConsumesOnce() {
        val dir = File(root, "pending")
        val first = PendingInputsStore(dir)
        first.save("s-1", PendingInputs.Snapshot(steering = listOf("stop and check"), followUp = listOf("then test")))

        val reloaded = PendingInputsStore(dir)
        val snap = reloaded.get("s-1")
        assertNotNull(snap)
        assertEquals(listOf("stop and check"), snap!!.steering)
        assertEquals(listOf("then test"), snap.followUp)

        val consumed = reloaded.consume("s-1")
        assertEquals(snap, consumed)
        assertNull(reloaded.get("s-1"))

        val third = PendingInputsStore(dir)
        assertNull(third.get("s-1"))
    }

    @Test
    fun toolApprovalCenterPersistsPendingAndRecoversAsInterruptedAfterCrash() = runTest {
        val dir = File(root, "approvals")
        val first = ToolApprovalCenter(directory = dir)
        val job = backgroundScope.launch {
            first.requestApproval(
                sessionId = "s-1",
                toolCallId = "call-1",
                toolName = "bash",
                riskLevel = ToolRiskLevel.STANDARD,
                reason = ToolApprovalReason.COMMAND_EXECUTION,
                command = "rm -rf build",
                detail = "Remove build folder",
                timeoutMs = 60_000L,
            )
        }
        runCurrent()
        assertEquals(1, first.pending.value.size)
        val approvalId = first.pending.value.single().id

        // Simulate abrupt process crash (reconstruct without resolving waiter)
        val recovered = ToolApprovalCenter(directory = dir)
        assertEquals(1, recovered.interrupted.value.size)
        assertEquals(approvalId, recovered.interrupted.value.single().id)
        assertEquals("bash", recovered.interrupted.value.single().toolName)

        val resolved = recovered.resolveInterrupted(approvalId, ToolApprovalDecision.ALLOW_SESSION)
        assertNotNull(resolved)
        assertTrue(recovered.interrupted.value.isEmpty())

        // Session grant survives into subsequent restart
        val afterGrant = ToolApprovalCenter(directory = dir)
        assertTrue(afterGrant.interrupted.value.isEmpty())
        val autoApproved = afterGrant.requestApproval(
            sessionId = "s-1",
            toolCallId = "call-2",
            toolName = "bash",
            riskLevel = ToolRiskLevel.STANDARD,
            reason = ToolApprovalReason.COMMAND_EXECUTION,
            command = "echo ok",
            detail = "Echo",
            timeoutMs = 1_000L,
        )
        assertEquals(ToolApprovalOutcome.Approved, autoApproved)
        job.cancel()
    }

    @Test
    fun jobRegistryMarksPersistedRunningJobsInterruptedOnRestart() = runTest {
        val dir = File(root, "jobs")
        val neverExits = CompletableDeferred<Int>()
        val runner = BackgroundCommandRunner { _, _ -> neverExits.await() }
        val first = JobRegistry(
            scope = backgroundScope,
            runner = runner,
            notifier = { _, _, _ -> },
            directory = dir,
        )
        val started = first.start("s-1", "long-build", "make all")
        assertNotNull(started.id)
        runCurrent()
        assertEquals(JobStatus.RUNNING, first.jobs.value.single().status)

        val restarted = JobRegistry(
            scope = backgroundScope,
            runner = runner,
            notifier = { _, _, _ -> },
            directory = dir,
        )
        val recoveredJob = restarted.jobs.value.single()
        assertEquals(started.id, recoveredJob.id)
        assertEquals(JobStatus.INTERRUPTED, recoveredJob.status)
        neverExits.complete(0)
    }

    @Test
    fun runLedgerPersistsProgressMetadataIntoInterruptedRun() = runTest {
        val dir = File(root, "runs")
        val first = RunLedger(dir)
        first.begin(
            sessionId = "s-1",
            runId = "run-1",
            startedAt = 1_000L,
            source = TurnSource.USER,
            promptPreview = "fix flaky test",
        )
        first.updateProgress(runId = "run-1", lastPhase = "tool", lastToolName = "bash")

        val restarted = RunLedger(dir)
        restarted.loadLeftovers()
        val interrupted = restarted.interruptedRuns.value.single()
        assertEquals("run-1", interrupted.runId)
        assertEquals("s-1", interrupted.sessionId)
        assertEquals("fix flaky test", interrupted.promptPreview)
        assertEquals("tool", interrupted.lastPhase)
        assertEquals("bash", interrupted.lastToolName)
    }

    @Test
    fun superTaskStoreTieredRecoveryAndMilestoneOutboxSurviveRestart() = runTest {
        val superDir = File(root, "super")
        val store = SuperTaskStore(superDir)
        store.ensure()

        val queued = WorkerRunRecord(
            workerId = "wrk-q",
            botRef = SuperRuntime.HOME_BOT_REF,
            botId = "home",
            botName = "PI",
            title = "Queued work",
            status = WorkerStatus.QUEUED,
        )
        val waiting = queued.copy(
            workerId = "wrk-w",
            title = "Waiting input",
            status = WorkerStatus.WAITING_INPUT,
            pendingQuestion = PendingQuestion(
                requestId = "q-1",
                sessionId = "worker:wrk-w",
                toolCallId = "tc-1",
                questions = listOf(UserQuestion(id = "u1", header = "Confirm", question = "Proceed?")),
            ),
        )
        val running = queued.copy(
            workerId = "wrk-r",
            title = "Running work",
            status = WorkerStatus.RUNNING,
        )

        store.upsertWorker(queued)
        store.saveQueuedPrompt("wrk-q", "Run full test suite", "super")
        store.upsertWorker(waiting)
        store.upsertWorker(running)
        val seq = store.recordMilestone("wrk-w", "Waiting for confirmation")
        assertEquals(1L, seq)
        store.close()

        val reopened = SuperTaskStore(superDir)
        reopened.ensure()
        val failed = reopened.recoverStaleLocalWorkers()
        assertEquals(listOf("wrk-r"), failed.map { it.workerId })
        assertEquals(WorkerStatus.QUEUED, reopened.getWorker("wrk-q")?.status)
        assertEquals(WorkerStatus.WAITING_INPUT, reopened.getWorker("wrk-w")?.status)
        assertEquals(WorkerStatus.FAILED, reopened.getWorker("wrk-r")?.status)

        val queuedList = reopened.listQueuedWork()
        assertEquals(1, queuedList.size)
        assertEquals("wrk-q", queuedList.single().workerId)
        assertEquals("Run full test suite", queuedList.single().prompt)

        val undelivered = reopened.listUndeliveredMilestones()
        assertEquals(listOf("wrk-w"), undelivered.map { it.worker.workerId })
        assertEquals("Waiting for confirmation", undelivered.single().summary)

        reopened.markMilestoneDelivered("wrk-w", seq)
        assertTrue(reopened.listUndeliveredMilestones().isEmpty())
        reopened.close()
    }
}
