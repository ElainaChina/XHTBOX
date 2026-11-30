package io.github.sadami3066.sora.runtime

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class PendingInputs(
    private val onChange: ((Snapshot) -> Unit)? = null,
) {
    data class Snapshot(
        val steering: List<String>,
        val followUp: List<String>,
    )

    private val lock = Any()
    private val steering = ArrayDeque<String>()
    private val followUp = ArrayDeque<String>()

    fun enqueue(kind: InputQueueKind, text: String) {
        val snap = synchronized(lock) {
            when (kind) {
                InputQueueKind.STEER -> steering.addLast(text)
                InputQueueKind.FOLLOW_UP -> followUp.addLast(text)
            }
            snapshotLocked()
        }
        onChange?.invoke(snap)
    }

    fun restore(snapshot: Snapshot) {
        synchronized(lock) {
            steering.clear()
            followUp.clear()
            snapshot.steering.forEach { steering.addLast(it) }
            snapshot.followUp.forEach { followUp.addLast(it) }
        }
    }

    fun discard(kind: InputQueueKind, text: String): Boolean {
        var snap: Snapshot? = null
        val removed = synchronized(lock) {
            val ok = when (kind) {
                InputQueueKind.STEER -> steering.remove(text)
                InputQueueKind.FOLLOW_UP -> followUp.remove(text)
            }
            if (ok) snap = snapshotLocked()
            ok
        }
        snap?.let { onChange?.invoke(it) }
        return removed
    }

    fun admit(text: String): InputQueueKind? {
        var snap: Snapshot? = null
        val kind = synchronized(lock) {
            val admitted = when {
                steering.isNotEmpty() -> {
                    if (steering.first() != text) return@synchronized null
                    steering.removeFirst()
                    InputQueueKind.STEER
                }

                followUp.isNotEmpty() && followUp.first() == text -> {
                    followUp.removeFirst()
                    InputQueueKind.FOLLOW_UP
                }

                else -> null
            }
            if (admitted != null) snap = snapshotLocked()
            admitted
        }
        snap?.let { onChange?.invoke(it) }
        return kind
    }

    fun snapshot(): Snapshot = synchronized(lock) { snapshotLocked() }

    fun drain(): List<QueuedInput> {
        var snap: Snapshot? = null
        val drained = synchronized(lock) {
            val items = buildList {
                while (steering.isNotEmpty()) add(QueuedInput(InputQueueKind.STEER, steering.removeFirst()))
                while (followUp.isNotEmpty()) add(QueuedInput(InputQueueKind.FOLLOW_UP, followUp.removeFirst()))
            }
            if (items.isNotEmpty()) snap = snapshotLocked()
            items
        }
        snap?.let { onChange?.invoke(it) }
        return drained
    }

    fun isEmpty(): Boolean = synchronized(lock) { steering.isEmpty() && followUp.isEmpty() }

    private fun snapshotLocked(): Snapshot = Snapshot(steering.toList(), followUp.toList())
}

/**
 * Durable crash-safe store for per-session queued steering/follow-up messages so inputs
 * queued while a run was busy are not silently lost across process restarts.
 */
class PendingInputsStore(
    private val directory: File?,
) {
    private val lock = Any()
    private val file: File? = directory?.let { File(it, FILE_NAME) }
    private val bySession = LinkedHashMap<String, PendingInputs.Snapshot>()

    init {
        loadFromDisk()
    }

    fun get(sessionId: String): PendingInputs.Snapshot? = synchronized(lock) { bySession[sessionId] }

    fun all(): Map<String, PendingInputs.Snapshot> = synchronized(lock) { bySession.toMap() }

    fun save(sessionId: String, snapshot: PendingInputs.Snapshot) {
        synchronized(lock) {
            if (snapshot.steering.isEmpty() && snapshot.followUp.isEmpty()) {
                if (bySession.remove(sessionId) == null) return
            } else {
                bySession[sessionId] = snapshot
            }
            persistLocked()
        }
    }

    fun consume(sessionId: String): PendingInputs.Snapshot? = synchronized(lock) {
        val removed = bySession.remove(sessionId) ?: return null
        persistLocked()
        removed
    }

    fun clear(sessionId: String) {
        synchronized(lock) {
            if (bySession.remove(sessionId) != null) persistLocked()
        }
    }

    private fun persistLocked() {
        val target = file ?: return
        val root = buildJsonObject {
            put("schemaVersion", SCHEMA_VERSION)
            putJsonArray("sessions") {
                bySession.forEach { (sessionId, snap) ->
                    add(
                        buildJsonObject {
                            put("sessionId", sessionId)
                            putJsonArray("steering") { snap.steering.forEach { add(JsonPrimitive(it)) } }
                            putJsonArray("followUp") { snap.followUp.forEach { add(JsonPrimitive(it)) } }
                        },
                    )
                }
            }
        }
        runCatching { AtomicFileIo.writeTextAtomicallySync(target, root.toString()) }
            .onFailure { logWarn(TAG, "failed to persist pending inputs", it) }
    }

    private fun loadFromDisk() {
        val target = file ?: return
        if (!target.isFile) return
        val text = runCatching { target.readText() }.getOrNull() ?: return
        if (text.isBlank()) return
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: run {
            AtomicFileIo.quarantineCorruptFile(target)
            return
        }
        val version = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
        val sessions = root["sessions"] as? JsonArray
        if (version != SCHEMA_VERSION || sessions == null) {
            AtomicFileIo.quarantineCorruptFile(target)
            return
        }
        sessions.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val sessionId = (obj["sessionId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val steering = (obj["steering"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()
            val followUp = (obj["followUp"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()
            if (steering.isNotEmpty() || followUp.isNotEmpty()) {
                bySession[sessionId] = PendingInputs.Snapshot(steering, followUp)
            }
        }
    }

    private companion object {
        const val TAG = "PendingInputsStore"
        const val SCHEMA_VERSION = 1
        const val FILE_NAME = "pending-inputs.json"
    }
}
