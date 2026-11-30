package io.github.sadami3066.sora.runtime

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class RuntimeMcp(
    private val mutex: Mutex,
    private val handles: ConcurrentHashMap<String, RuntimeHandle>,
) {
    private val mcpMutex = Mutex()

    /**
     * Reloads MCP server configs across all open session handles.
     * Returns session IDs that now have enabled MCP servers while missing the deferred
     * `tool_search` entry (for example, sessions created when 0 MCP servers were configured)
     * so callers can upgrade them to a full reconfigure.
     */
    suspend fun reload(): List<String> = mcpMutex.withLock {
        withContext(Dispatchers.IO) {
            val targets = mutex.withLock { handles.values.toList() }
            val needsReconfigure = mutableListOf<String>()
            for (handle in targets) {
                if (reloadHandleLocked(handle)) {
                    needsReconfigure += handle.session.sessionId
                }
            }
            needsReconfigure
        }
    }

    suspend fun reloadHandle(handle: RuntimeHandle): Boolean = mcpMutex.withLock {
        withContext(Dispatchers.IO) {
            reloadHandleLocked(handle)
        }
    }

    private suspend fun reloadHandleLocked(handle: RuntimeHandle): Boolean {
        val loaded = runCatching { handle.engine.loadMcpServers() }
        if (loaded.isFailure) {
            logError(TAG, "mcp reload config failed session=${handle.session.sessionId}", loaded.exceptionOrNull())
            return false
        }
        val servers = loaded.getOrThrow()
        runCatching { handle.session.reloadMcp(servers) }
            .onFailure { logError(TAG, "mcp reload failed session=${handle.session.sessionId}", it) }
        logState(handle, "reload")
        val hasEnabled = servers.values.any { it.enabled }
        val hasToolSearch = "tool_search" in handle.session.activeToolNames
        return hasEnabled && !hasToolSearch
    }

    suspend fun reconnect(server: String) = mcpMutex.withLock {
        withContext(Dispatchers.IO) {
            val targets = mutex.withLock { handles.values.toList() }
            for (handle in targets) {
                runCatching { handle.session.reconnectMcp(server) }
                    .onFailure { logError(TAG, "mcp reconnect failed session=${handle.session.sessionId} server=$server", it) }
                logState(handle, "reconnect")
            }
        }
    }

    fun logState(handle: RuntimeHandle, phase: String) {
        runCatching {
            val servers = handle.session.mcpServers().joinToString { status ->
                "${status.name}=${status.state}/${status.toolCount}/${status.lastError.orEmpty()}"
            }
            val deferred = handle.session.deferredMcpToolCount()
            val loaded = handle.session.activeToolNames.count { it.startsWith("mcp__") }
            logInfo(TAG, "mcp $phase session=${handle.session.sessionId} servers=[$servers] deferred=$deferred loaded=$loaded")
        }.onFailure { logError(TAG, "mcp $phase state unavailable", it) }
    }
}
