package io.github.whywood.superpi.remote

import io.github.whywood.superpi.data.relay.RemoteHistoryDto
import io.github.whywood.superpi.runtime.AgentRuntime
import io.github.whywood.superpi.runtime.ConversationSummary
import io.github.whywood.superpi.runtime.RuntimeWorkspace
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

object RemoteSessionBrowser {
    private val lineJson = Json { ignoreUnknownKeys = true }
    private val workspaceLocks = ConcurrentHashMap<String, Mutex>()

    private fun workspaceLock(workspace: RuntimeWorkspace): Mutex =
        workspaceLocks.computeIfAbsent(workspace.id) { Mutex() }

    fun readPeerSessionId(file: File): String? {
        if (!file.isFile) return null
        return runCatching {
            var found: String? = null
            file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (!line.contains(RemoteSessionCache.CUSTOM_TYPE)) continue
                    val obj = runCatching { lineJson.parseToJsonElement(line).jsonObject }.getOrNull() ?: continue
                    if ((obj["customType"] as? JsonPrimitive)?.contentOrNull != RemoteSessionCache.CUSTOM_TYPE) continue
                    val data = obj["data"] as? JsonObject ?: continue
                    val peer = (data["peerSessionId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    found = peer
                }
            }
            found
        }.getOrNull()
    }

    suspend fun ensureStubMirror(
        runtime: AgentRuntime,
        agentDir: File,
        workspace: RuntimeWorkspace,
        peerSessionId: String,
        title: String? = null,
        updatedAt: Long = System.currentTimeMillis(),
        pinned: Boolean = false,
        archived: Boolean = false,
    ): ConversationSummary = workspaceLock(workspace).withLock {
        val remote = workspace.remote ?: error("workspace is not remote")
        val existing = findMirrorByPeerSession(runtime.sessions(workspace.id), peerSessionId)
        if (existing != null) return@withLock existing
        val cache = RemoteSessionCache.create(File(workspace.cwd), agentDir, persistEmpty = true)
        try {
            cache.appendRemoteMapping(remote.deviceId, remote.botId, peerSessionId)
            val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanTitle != null) {
                cache.appendName(cleanTitle)
            }
            val filePath = cache.sessionFile ?: error("session cache file is unavailable")
            val sessionId = cache.sessionId
            cache.close()
            if (pinned) {
                runCatching { runtime.setSessionPinned(sessionId, true) }
            }
            ConversationSummary(
                id = sessionId,
                title = cleanTitle ?: "New chat",
                updatedAt = updatedAt,
                filePath = filePath,
                cwd = workspace.cwd,
                pinned = pinned,
                archived = archived,
            )
        } catch (error: Exception) {
            runCatching { cache.close() }
            throw error
        }
    }

    data class MaterializeInPlaceResult(
        val summary: ConversationSummary,
        val updated: Boolean,
    )

    suspend fun pruneStaleMirrors(
        runtime: AgentRuntime,
        workspace: RuntimeWorkspace,
        authoritativePeerSessionIds: Set<String>,
    ): List<String> = workspaceLock(workspace).withLock {
        if (workspace.remote == null) return@withLock emptyList()
        val activeLocal = runCatching { runtime.sessions(workspace.id) }.getOrDefault(emptyList())
        val archivedLocal = runCatching {
            runtime.archivedSessions().filter { it.cwd == workspace.cwd }
        }.getOrDefault(emptyList())
        val candidates = (activeLocal + archivedLocal).distinctBy { it.id }
        val busyIds = runtime.busySessionIds.value
        val deletedIds = mutableListOf<String>()
        for (summary in candidates) {
            if (summary.id in busyIds || RemoteSessionRegistry.isPassiveStreaming(summary.id)) continue
            val file = File(summary.filePath)
            if (!RemoteSessionCache.isCacheFile(file)) continue
            val peerId = readPeerSessionId(file)
                ?: RemoteSessionRegistry.peerSessionId(summary.id)
                ?: continue
            if (peerId !in authoritativePeerSessionIds) {
                runCatching { runtime.deleteSession(summary.id) }
                deletedIds += summary.id
            }
        }
        deletedIds
    }

    suspend fun materializeHistoryInPlace(
        runtime: AgentRuntime,
        agentDir: File,
        workspace: RuntimeWorkspace,
        history: RemoteHistoryDto,
        existingSummary: ConversationSummary? = null,
    ): ConversationSummary =
        materializeHistoryInPlaceDetailed(runtime, agentDir, workspace, history, existingSummary).summary

    suspend fun materializeHistoryInPlaceDetailed(
        runtime: AgentRuntime,
        agentDir: File,
        workspace: RuntimeWorkspace,
        history: RemoteHistoryDto,
        existingSummary: ConversationSummary? = null,
    ): MaterializeInPlaceResult = workspaceLock(workspace).withLock {
        val remote = workspace.remote ?: error("workspace is not remote")
        val digest = computeDigest(history)
        val existing = existingSummary ?: findMirrorByPeerSession(runtime.sessions(workspace.id), history.sessionId)
        if (existing == null || existing.filePath.isBlank()) {
            val created = checkNotNull(
                materializeHistoryLocked(
                    runtime = runtime,
                    agentDir = agentDir,
                    workspace = workspace,
                    history = history,
                    skipIfUnchanged = false,
                ),
            )
            return@withLock MaterializeInPlaceResult(created, updated = true)
        }
        val existingFile = File(existing.filePath)
        if (existingFile.isFile) {
            val existingCache = runCatching { RemoteSessionCache.open(existingFile) }.getOrNull()
            if (existingCache != null) {
                val (upToDate, preserveLocalTail) = try {
                    (existingCache.historyDigest == digest) to existingCache.hasUnconfirmedTailUserMessage()
                } finally {
                    runCatching { existingCache.close() }
                }
                if (upToDate || preserveLocalTail) {
                    return@withLock MaterializeInPlaceResult(existing, updated = false)
                }
            }
        }
        if (existing.id in runtime.busySessionIds.value || RemoteSessionRegistry.isPassiveStreaming(existing.id)) {
            return@withLock MaterializeInPlaceResult(existing, updated = false)
        }
        val closed = runCatching { runtime.closeSessionWithoutMemory(existing.id) }.isSuccess
        if (!closed) {
            return@withLock MaterializeInPlaceResult(existing, updated = false)
        }
        val cache = RemoteSessionCache.recreateInPlace(existingFile, existing.id, File(workspace.cwd))
        try {
            cache.hydrateRemoteHistory(remote.deviceId, remote.botId, history, digest)
            val title = history.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: cache.name()?.takeIf { it.isNotBlank() }
                ?: existing.title.ifBlank { "New chat" }
            cache.close()
            MaterializeInPlaceResult(
                summary = existing.copy(
                    title = title,
                    filePath = existingFile.absolutePath,
                    cwd = workspace.cwd,
                ),
                updated = true,
            )
        } catch (error: Exception) {
            runCatching { cache.close() }
            throw error
        }
    }

    suspend fun materializeHistory(
        runtime: AgentRuntime,
        agentDir: File,
        workspace: RuntimeWorkspace,
        history: RemoteHistoryDto,
        skipIfUnchanged: Boolean = false,
    ): ConversationSummary? = workspaceLock(workspace).withLock {
        materializeHistoryLocked(runtime, agentDir, workspace, history, skipIfUnchanged)
    }

    private suspend fun materializeHistoryLocked(
        runtime: AgentRuntime,
        agentDir: File,
        workspace: RuntimeWorkspace,
        history: RemoteHistoryDto,
        skipIfUnchanged: Boolean,
    ): ConversationSummary? {
        val remote = workspace.remote ?: error("workspace is not remote")
        val digest = computeDigest(history)
        val existingSummaries = runtime.sessions(workspace.id)
        val existing = findMirrorByPeerSession(existingSummaries, history.sessionId)
        var preservePinned = false
        if (existing != null) {
            val existingCache = runCatching { RemoteSessionCache.open(File(existing.filePath)) }.getOrNull()
            if (existingCache != null) {
                val (upToDate, preserveLocalTail) = try {
                    (existingCache.historyDigest == digest) to existingCache.hasUnconfirmedTailUserMessage()
                } finally {
                    runCatching { existingCache.close() }
                }
                if (upToDate || preserveLocalTail) return if (skipIfUnchanged) null else existing
            }
            if (existing.id in runtime.busySessionIds.value || RemoteSessionRegistry.isPassiveStreaming(existing.id)) {
                return if (skipIfUnchanged) null else existing
            }
            preservePinned = existing.pinned
            runCatching { runtime.deleteSession(existing.id) }
        }
        val cache = RemoteSessionCache.create(File(workspace.cwd), agentDir, persistEmpty = true)
        try {
            cache.hydrateRemoteHistory(remote.deviceId, remote.botId, history, digest)
            val filePath = cache.sessionFile ?: error("session cache file is unavailable")
            val sessionId = cache.sessionId
            val title = history.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: cache.name()?.takeIf { it.isNotBlank() }
                ?: "New chat"
            cache.close()
            if (preservePinned) {
                runCatching { runtime.setSessionPinned(sessionId, true) }
            }
            return ConversationSummary(
                id = sessionId,
                title = title,
                updatedAt = System.currentTimeMillis(),
                filePath = filePath,
                cwd = workspace.cwd,
                pinned = preservePinned,
                archived = false,
            )
        } catch (error: Exception) {
            runCatching { cache.close() }
            throw error
        }
    }

    suspend fun findMirrorByPeerSession(
        summaries: List<ConversationSummary>,
        peerSessionId: String,
    ): ConversationSummary? {
        val encodedId = JsonPrimitive(peerSessionId).toString()
        val needle = "\"peerSessionId\":$encodedId"
        for (summary in summaries) {
            val file = File(summary.filePath)
            if (!file.isFile) continue
            val candidate = runCatching {
                file.bufferedReader().useLines { lines ->
                    lines.any { it.contains(needle) }
                }
            }.getOrDefault(false)
            if (!candidate) continue
            val cache = runCatching { RemoteSessionCache.open(file) }.getOrNull() ?: continue
            val matched = try {
                cache.peerSessionId == peerSessionId
            } finally {
                runCatching { cache.close() }
            }
            if (matched) return summary
        }
        return null
    }

    private fun computeDigest(history: RemoteHistoryDto): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(history.sessionId.toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update((history.title ?: "").toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update(history.busy.toString().toByteArray(Charsets.UTF_8))
        digest.update(0)
        digest.update((history.seq?.toString() ?: "").toByteArray(Charsets.UTF_8))
        digest.update(0)
        for (item in history.messages) {
            digest.update(item.toString().toByteArray(Charsets.UTF_8))
            digest.update('\n'.code.toByte())
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }
}
