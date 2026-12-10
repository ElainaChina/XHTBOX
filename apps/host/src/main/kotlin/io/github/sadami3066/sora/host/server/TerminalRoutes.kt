package io.github.sadami3066.sora.host.server

import io.github.sadami3066.sora.host.core.PermissionMode
import io.github.sadami3066.sora.host.core.SoraController
import io.github.sadami3066.sora.host.core.TerminalEvent
import io.github.sadami3066.sora.host.core.TerminalInfo
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.ClosedWriteChannelException
import io.ktor.utils.io.writeStringUtf8
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SetBotPermissionRequest(
    val mode: String,
)

@Serializable
data class CreateTerminalRequest(
    val worktreeId: String? = null,
    val fresh: Boolean = false,
)

@Serializable
data class TerminalInfoDto(
    val id: String,
    val botId: String,
    val cwd: String,
    val shell: String,
    val alive: Boolean,
    val createdAt: Long,
    val history: String = "",
)

@Serializable
data class TerminalInputRequest(
    val data: String,
)

@Serializable
data class TerminalResizeRequest(
    val cols: Int,
    val rows: Int,
)

@Serializable
data class TerminalStreamFrame(
    val type: String,
    val data: String = "",
    val exitCode: Int? = null,
)

private const val MAX_TERMINAL_INPUT_CHARS = 64 * 1024
private val termJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }

internal fun Route.installTerminalRoutes(
    controller: SoraController,
    serverScope: CoroutineScope,
) {
    // ── Bot 4-Tier Permission Policy ─────────────────────────────────────────
    put("/v1/bots/{id}/permission") {
        val botId = call.parameters["id"].orEmpty().trim()
        val bot = controller.botRegistry.findBotById(botId)
        if (bot == null) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Bot not found: $botId"))
            return@put
        }
        val req = call.receive<SetBotPermissionRequest>()
        val mode = PermissionMode.parseWireOrNull(req.mode)
        if (mode == null) {
            call.respond(
                HttpStatusCode.BadRequest,
                ApiErrorResponse("Invalid permission mode: ${req.mode}. Expected one of: read_only, ask_commands, workspace_auto, full_auto"),
            )
            return@put
        }
        val previousMode = controller.permissionModeForBot(bot.id)
        controller.settingsStore.update { cur ->
            val nextMap = cur.botPermissionModes.toMutableMap()
            nextMap[bot.id] = mode.wire
            cur.copy(botPermissionModes = nextMap)
        }
        if (mode.ordinal < previousMode.ordinal) {
            runCatching {
                val botCwds = controller.cwdsForLocalBot(bot)
                controller.runtimeHost.allSessions()
                    .filter { s -> runCatching { controller.paths.normalizePath(s.cwd) }.getOrNull() in botCwds }
                    .forEach { s ->
                        controller.toolApprovalCenter.clearSessionGrants(s.id)
                        controller.toolApprovalCenter.cancelForSession(s.id)
                    }
            }
            if (controller.isLocalWorkerPoolInitialized) {
                runCatching {
                    controller.localWorkerPool.list(bot.id).forEach { w ->
                        controller.toolApprovalCenter.cancelForWorker(w.workerId)
                        controller.toolApprovalCenter.clearSessionGrants(
                            io.github.sadami3066.sora.runtime.SuperRuntime.workerSessionId(w.workerId),
                        )
                    }
                }
            }
        }
        controller.notifyBotsChanged("permission:${bot.id}:${mode.wire}")
        call.respond(HealthResponse(ok = true))
    }

    // ── Embedded Interactive Terminal ────────────────────────────────────────
    get("/v1/bots/{id}/terminals") {
        val botId = call.parameters["id"].orEmpty().trim()
        val bot = controller.botRegistry.findBotById(botId)
        if (bot == null) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Bot not found: $botId"))
            return@get
        }
        call.respond(controller.ptySessionManager.listForBot(bot.id).map { it.toDto() })
    }

    post("/v1/bots/{id}/terminals") {
        val botId = call.parameters["id"].orEmpty().trim()
        val bot = controller.botRegistry.findBotById(botId)
        if (bot == null) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Bot not found: $botId"))
            return@post
        }
        val req = runCatching { call.receive<CreateTerminalRequest>() }.getOrDefault(CreateTerminalRequest())
        val targetDir = if (!req.worktreeId.isNullOrBlank()) {
            val wt = controller.worktreeManager.findById(req.worktreeId.trim())
            if (wt == null || wt.botId != bot.id) {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Worktree not found"))
                return@post
            }
            File(wt.worktreePath)
        } else {
            File(bot.cwd)
        }
        try {
            val created = withContext(Dispatchers.IO) {
                controller.ptySessionManager.createOrReuse(bot.id, targetDir, fresh = req.fresh)
            }
            call.respond(HttpStatusCode.Created, created.toDto())
        } catch (err: Exception) {
            if (err is CancellationException) throw err
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse(err.message ?: "Unable to start terminal"))
        }
    }

    get("/v1/terminals/{termId}/stream") {
        val termId = call.parameters["termId"].orEmpty().trim()
        val info = controller.ptySessionManager.getInfo(termId)
        val flow = controller.ptySessionManager.eventsFlow(termId)
        if (info == null || flow == null) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Terminal not found: $termId"))
            return@get
        }
        call.response.cacheControl(CacheControl.NoCache(null))
        call.response.header(HttpHeaders.Connection, "keep-alive")
        call.response.header("X-Accel-Buffering", "no")
        call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
            val outbound = Channel<String>(capacity = 256, onBufferOverflow = BufferOverflow.SUSPEND)
            controller.ptySessionManager.attachSubscriber(termId)
            try {
                coroutineScope {
                    val parentJob = coroutineContext[Job]
                    val shutdownWatcher = serverScope.coroutineContext[Job]?.invokeOnCompletion {
                        outbound.close()
                        parentJob?.cancel()
                    }
                    try {
                        val writerJob = launch {
                            for (frame in outbound) {
                                writeStringUtf8(frame)
                                flush()
                            }
                        }
                        if (info.history.isNotEmpty()) {
                            val initFrame = termJson.encodeToString(
                                TerminalStreamFrame.serializer(),
                                TerminalStreamFrame(type = "history", data = info.history),
                            )
                            outbound.send("event: history\ndata: $initFrame\n\n")
                        }
                        if (!info.alive) {
                            val exitFrame = termJson.encodeToString(
                                TerminalStreamFrame.serializer(),
                                TerminalStreamFrame(type = "exit", exitCode = info.exitCode ?: -1),
                            )
                            outbound.send("event: exit\ndata: $exitFrame\n\n")
                            outbound.close()
                            writerJob.join()
                            return@coroutineScope
                        }
                        val heartbeatJob = launch {
                            while (isActive) {
                                delay(15_000L)
                                outbound.trySend(": heartbeat\n\n")
                            }
                        }
                        val collectorJob = launch {
                            flow.transformWhile { ev ->
                                emit(ev)
                                ev.type != "exit"
                            }.collect { ev: TerminalEvent ->
                                val payload = termJson.encodeToString(
                                    TerminalStreamFrame.serializer(),
                                    TerminalStreamFrame(type = ev.type, data = ev.data, exitCode = ev.exitCode),
                                )
                                val frame = "event: ${ev.type}\ndata: $payload\n\n"
                                outbound.send(frame)
                            }
                            heartbeatJob.cancel()
                            outbound.close()
                        }
                        writerJob.join()
                        collectorJob.cancel()
                        heartbeatJob.cancel()
                    } finally {
                        shutdownWatcher?.dispose()
                        outbound.close()
                    }
                }
            } catch (_: ClosedWriteChannelException) {
            } catch (_: IOException) {
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                controller.ptySessionManager.detachSubscriber(termId)
            }
        }
    }

    post("/v1/terminals/{termId}/input") {
        val termId = call.parameters["termId"].orEmpty().trim()
        val req = call.receive<TerminalInputRequest>()
        if (req.data.length > MAX_TERMINAL_INPUT_CHARS) {
            call.respond(HttpStatusCode.PayloadTooLarge, ApiErrorResponse("Terminal input exceeds 64 KB limit"))
            return@post
        }
        val ok = withContext(Dispatchers.IO) {
            controller.ptySessionManager.writeInput(termId, req.data)
        }
        if (!ok) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Terminal is closed or not found"))
        } else {
            call.respond(HealthResponse(ok = true))
        }
    }

    post("/v1/terminals/{termId}/resize") {
        val termId = call.parameters["termId"].orEmpty().trim()
        val req = call.receive<TerminalResizeRequest>()
        val ok = withContext(Dispatchers.IO) {
            controller.ptySessionManager.resize(termId, req.cols, req.rows)
        }
        if (!ok) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Terminal is closed or not found"))
        } else {
            call.respond(HealthResponse(ok = true))
        }
    }

    delete("/v1/terminals/{termId}") {
        val termId = call.parameters["termId"].orEmpty().trim()
        val ok = controller.ptySessionManager.kill(termId)
        if (!ok) {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("Terminal not found: $termId"))
        } else {
            call.respond(HealthResponse(ok = true))
        }
    }
}

private fun TerminalInfo.toDto() = TerminalInfoDto(
    id = id,
    botId = botId,
    cwd = cwd,
    shell = shell,
    alive = alive,
    createdAt = createdAt,
    history = history,
)
