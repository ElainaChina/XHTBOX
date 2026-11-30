package io.github.sadami3066.sora.data

import io.github.sadami3066.sora.runtime.BaseToolCatalog
import io.github.sadami3066.sora.runtime.MemoryAccessScope
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class WorkspaceToolPolicy(
    val allCapabilities: Boolean = false,
    val skills: Set<String> = emptySet(),
    val plugins: Set<String> = emptySet(),
    val mcpServers: Set<String> = emptySet(),
    val screenTools: Boolean = false,
    val miniappTools: Boolean = false,
    val browserTools: Boolean? = null,
    val memoryScope: MemoryAccessScope? = null,
    val memoryDispatch: Boolean? = null,
    val disabledBaseTools: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = !allCapabilities && skills.isEmpty() && plugins.isEmpty() &&
            mcpServers.isEmpty() && !screenTools && !miniappTools &&
            browserTools == null &&
            memoryScope == null && memoryDispatch == null &&
            disabledBaseTools.isEmpty()

    fun enabledSkills(installed: Set<String>): Set<String> = resolve(installed, skills)

    fun enabledPlugins(installed: Set<String>): Set<String> = resolve(installed, plugins)

    fun enabledMcpServers(installed: Set<String>): Set<String> = resolve(installed, mcpServers)

    fun isBaseToolEnabled(toolName: String): Boolean = BaseToolCatalog.isEnabled(toolName, disabledBaseTools)

    fun effectiveBrowserTools(defaultEnabled: Boolean = false): Boolean = browserTools ?: defaultEnabled

    fun effectiveMemoryScope(): MemoryAccessScope = memoryScope ?: MemoryAccessScope.PERSONAL

    fun effectiveMemoryDispatch(isHome: Boolean = allCapabilities): Boolean =
        if (effectiveMemoryScope() == MemoryAccessScope.OFF) false else (memoryDispatch ?: isHome)

    private fun resolve(installed: Set<String>, selection: Set<String>): Set<String> =
        if (allCapabilities) installed - selection else installed.intersect(selection)
}

class WorkspaceToolPolicyStore(private val file: File) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val mutex = Mutex()

    @Volatile
    private var cache: Map<String, WorkspaceToolPolicy> = readFromDisk()

    private val _changes = MutableStateFlow(0L)

    val changes: StateFlow<Long> = _changes.asStateFlow()

    private val _cwdChanges = MutableSharedFlow<String>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val cwdChanges: SharedFlow<String> = _cwdChanges.asSharedFlow()

    fun policyForCwd(cwd: String): WorkspaceToolPolicy {
        if (cwd.isBlank()) return WorkspaceToolPolicy()
        return cache[key(cwd)] ?: WorkspaceToolPolicy()
    }

    suspend fun reload(): Map<String, WorkspaceToolPolicy> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val reloaded = readFromDisk()
            cache = reloaded
            _changes.value += 1
            reloaded
        }
    }

    suspend fun update(
        cwd: String,
        policy: WorkspaceToolPolicy,
        emitCwdChange: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        if (cwd.isBlank()) return@withContext
        mutex.withLock {
            val sanitized = policy.copy(
                disabledBaseTools = BaseToolCatalog.sanitizeDisabled(policy.disabledBaseTools),
            )
            val latest = readFromDisk()
            val key = key(cwd)
            val next = if (sanitized.isEmpty) latest - key else latest + (key to sanitized)
            writeToDisk(next)
            cache = next
            _changes.value += 1
            if (emitCwdChange) {
                _cwdChanges.tryEmit(key)
            }
        }
    }

    private fun key(cwd: String): String =
        runCatching { File(cwd).canonicalPath }.getOrDefault(File(cwd).absolutePath)

    private fun readFromDisk(): Map<String, WorkspaceToolPolicy> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            buildMap {
                root.forEach { (cwd, element) ->
                    val item = element as? JsonObject ?: return@forEach
                    put(
                        cwd,
                        WorkspaceToolPolicy(
                            allCapabilities = (item["allCapabilities"] as? JsonPrimitive)?.booleanOrNull ?: false,
                            skills = item.stringSet("skills"),
                            plugins = item.stringSet("plugins"),
                            mcpServers = item.stringSet("mcpServers"),
                            screenTools = (item["screenTools"] as? JsonPrimitive)?.booleanOrNull ?: false,
                            miniappTools = (item["miniappTools"] as? JsonPrimitive)?.booleanOrNull ?: false,
                            browserTools = (item["browserTools"] as? JsonPrimitive)?.booleanOrNull,
                            memoryScope = (item["memoryScope"] as? JsonPrimitive)?.contentOrNull
                                ?.takeIf { it.isNotBlank() }
                                ?.let { MemoryAccessScope.fromWire(it) },
                            memoryDispatch = (item["memoryDispatch"] as? JsonPrimitive)?.booleanOrNull,
                            disabledBaseTools = BaseToolCatalog.sanitizeDisabled(item.stringSet("disabledBaseTools")),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeToDisk(policies: Map<String, WorkspaceToolPolicy>) {
        val root = buildJsonObject {
            policies.forEach { (cwd, policy) ->
                put(
                    cwd,
                    buildJsonObject {
                        put("allCapabilities", policy.allCapabilities)
                        put("skills", buildJsonArray { policy.skills.forEach { add(JsonPrimitive(it)) } })
                        put("plugins", buildJsonArray { policy.plugins.forEach { add(JsonPrimitive(it)) } })
                        put("mcpServers", buildJsonArray { policy.mcpServers.forEach { add(JsonPrimitive(it)) } })
                        put("screenTools", policy.screenTools)
                        put("miniappTools", policy.miniappTools)
                        policy.browserTools?.let { put("browserTools", it) }
                        policy.memoryScope?.let { put("memoryScope", it.wire) }
                        policy.memoryDispatch?.let { put("memoryDispatch", it) }
                        if (policy.disabledBaseTools.isNotEmpty()) {
                            put(
                                "disabledBaseTools",
                                buildJsonArray { policy.disabledBaseTools.sorted().forEach { add(JsonPrimitive(it)) } },
                            )
                        }
                    },
                )
            }
        }
        val parent = file.parentFile ?: File(".")
        parent.mkdirs()
        val tempPath = Files.createTempFile(parent.toPath(), ".${file.name}.", ".tmp")
        val temp = tempPath.toFile()
        try {
            temp.writeText(json.encodeToString(JsonObject.serializer(), root), Charsets.UTF_8)
            try {
                Files.move(
                    tempPath,
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tempPath, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(tempPath) }
        }
    }

    private fun JsonObject.stringSet(key: String): Set<String> {
        val array = this[key] as? JsonArray ?: return emptySet()
        return buildSet {
            for (element in array) {
                (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }
}
