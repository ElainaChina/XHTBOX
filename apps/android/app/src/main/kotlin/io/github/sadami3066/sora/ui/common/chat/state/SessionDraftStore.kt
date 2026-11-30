package io.github.sadami3066.sora.ui.common.chat.state

import android.net.Uri
import io.github.sadami3066.sora.conversation.ConversationStrings
import io.github.sadami3066.sora.data.AttachmentImport
import io.github.sadami3066.sora.data.AttachmentKind
import io.github.sadami3066.sora.data.AttachmentRef
import io.github.sadami3066.sora.data.AttachmentStore
import io.github.sadami3066.sora.data.NormalizedImage
import io.github.sadami3066.sora.data.encodeAttachmentBlock
import io.github.sadami3066.sora.design.markdownToPlainText
import io.github.sadami3066.sora.runtime.AtomicFileIo
import io.github.sadami3066.sora.runtime.ImagePart
import io.github.sadami3066.sora.ui.common.chat.ChatUiState
import io.github.sadami3066.sora.ui.common.chat.QuotedMessage
import io.github.sadami3066.sora.ui.common.chat.ScrollAnchor
import java.io.File
import java.util.LinkedHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal data class SessionDraft(
    val input: String = "",
    val quote: QuotedMessage? = null,
    val attachments: List<AttachmentRef> = emptyList(),
    val scrollAnchor: ScrollAnchor? = null,
)

internal class SessionDraftStore(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val attachmentStore: AttachmentStore,
    private val normalizeImage: suspend (File, String) -> NormalizedImage?,
    private val state: () -> ChatUiState,
    private val strings: () -> ConversationStrings,
    private val updateState: ((ChatUiState) -> ChatUiState) -> Unit,
    private val storageDir: File? = null,
) {
    private val lock = Any()
    private val drafts = LinkedHashMap<String, SessionDraft>(16, 0.75f, true)
    private val importer = AttachmentImporter(attachmentStore, scope, ioDispatcher)
    private val storeFile: File? = storageDir?.let { File(it, DRAFTS_FILE_NAME) }
    private var activeSessionId: String? = null
    private var persistJob: Job? = null

    init {
        loadFromDisk()
    }

    fun persistedActiveSessionId(): String? = synchronized(lock) { activeSessionId }

    fun rememberActiveSession(sessionId: String?) {
        val clean = sessionId?.trim()?.takeIf { it.isNotEmpty() }
        val changed = synchronized(lock) {
            if (activeSessionId == clean) {
                false
            } else {
                activeSessionId = clean
                true
            }
        }
        if (changed) flushAsync()
    }

    fun remember(sessionId: String, current: ChatUiState) {
        synchronized(lock) {
            val existing = drafts[sessionId] ?: SessionDraft()
            val updated = existing.copy(
                input = current.input,
                quote = current.quote,
                attachments = current.attachments,
            )
            if (updated.isBlankContent() && updated.scrollAnchor == null) {
                drafts.remove(sessionId)
            } else {
                drafts[sessionId] = updated
                trimLruLocked()
            }
        }
        schedulePersist()
    }

    fun clearDraft(sessionId: String) {
        synchronized(lock) {
            val existing = drafts[sessionId]
            if (existing?.scrollAnchor != null) {
                drafts[sessionId] = SessionDraft(scrollAnchor = existing.scrollAnchor)
            } else {
                drafts.remove(sessionId)
            }
        }
        flushAsync()
    }

    fun restore(sessionId: String): SessionDraft? = synchronized(lock) { drafts[sessionId] }

    fun forget(sessionId: String) {
        synchronized(lock) { drafts.remove(sessionId) }
        flushAsync()
    }

    fun retainOnly(sessionIds: Set<String>) {
        synchronized(lock) { drafts.keys.retainAll(sessionIds) }
        flushAsync()
    }

    fun reopen(from: String, to: String) {
        synchronized(lock) {
            drafts.remove(from)?.let { draft -> drafts[to] = draft }
            if (activeSessionId == from) activeSessionId = to
        }
        flushAsync()
    }

    fun updateAnchor(sessionId: String, index: Int, offset: Int, atBottom: Boolean = false) {
        if (index < 0) return
        synchronized(lock) {
            drafts[sessionId] = (drafts[sessionId] ?: SessionDraft()).copy(
                scrollAnchor = ScrollAnchor(index, offset.coerceAtLeast(0), atBottom),
            )
        }
    }

    fun anchor(sessionId: String): ScrollAnchor? = synchronized(lock) { drafts[sessionId]?.scrollAnchor }

    fun updateInput(value: String) {
        updateState { it.copy(input = value, error = null) }
        syncCurrentSessionDraft(flushImmediately = value.isEmpty())
    }

    fun setQuote(messageId: Long, text: String) {
        val excerpt = quoteExcerpt(text)
        if (excerpt.isEmpty()) return
        updateState { it.copy(quote = QuotedMessage(messageId, excerpt)) }
        syncCurrentSessionDraft(flushImmediately = false)
    }

    fun clearQuote() {
        updateState { if (it.quote == null) it else it.copy(quote = null) }
        syncCurrentSessionDraft(flushImmediately = false)
    }

    fun attach(uri: Uri) {
        val current = state()
        if (current.switchingConversation) return
        val sessionId = current.conversationId ?: return
        val root = attachmentRoot(current) ?: return updateState { it.copy(error = strings().preparingSession) }
        if (current.attachments.size >= MAX_ATTACHMENTS) return updateState { it.copy(error = strings().maxAttachments) }
        importAttachment(sessionId, root) { attachmentStore.import(uri, root) }
    }

    fun importAttachment(sessionId: String, root: File, load: suspend () -> AttachmentImport) {
        importer.import(
            sessionId = sessionId,
            root = root,
            currentSession = { state().conversationId },
            attachmentCount = { state().attachments.size },
            load = load,
            onStart = {
                if (state().conversationId == sessionId) updateState { it.copy(importingAttachment = true) }
            },
            onImported = { ref ->
                updateState { it.copy(attachments = it.attachments + ref, error = null) }
                syncCurrentSessionDraft(flushImmediately = false)
            },
            onFailure = { failure ->
                updateState {
                    it.copy(
                        error = when (failure) {
                            AttachmentImportFailure.LIMIT -> strings().maxAttachments
                            AttachmentImportFailure.TOO_LARGE -> strings().attachmentTooLarge
                            AttachmentImportFailure.INSUFFICIENT_SPACE -> strings().insufficientSpace
                            AttachmentImportFailure.UNSUPPORTED_IMAGE -> strings().unsupportedImage
                            AttachmentImportFailure.FAILED -> strings().attachmentFailed
                        },
                    )
                }
            },
            onFinished = {
                if (state().conversationId == sessionId) updateState { it.copy(importingAttachment = false) }
            },
        )
    }

    fun removeAttachment(id: String) {
        updateState { it.copy(attachments = it.attachments.filterNot { ref -> ref.id == id }) }
        syncCurrentSessionDraft(flushImmediately = false)
    }

    fun flushNow() {
        val file = storeFile ?: return
        persistJob?.cancel()
        persistJob = null
        val payload = encodeSnapshot()
        runCatching { AtomicFileIo.writeTextAtomicallySync(file, payload) }
    }

    fun mergeDroppedInput(input: String, dropped: List<String>): String =
        mergeDroppedInputText(input, dropped)

    fun attachmentRoot(current: ChatUiState): File? =
        current.conversationCwd.takeIf { it.isNotBlank() }?.let(::File)

    fun imageRefs(attachments: List<AttachmentRef>): List<AttachmentRef> =
        attachments.filter { it.kind == AttachmentKind.IMAGE }

    fun buildPrompt(quote: QuotedMessage?, attachments: List<AttachmentRef>, body: String): String = buildString {
        if (quote != null) {
            append(quote.text.lineSequence().joinToString("\n") { "> $it" })
            append("\n\n")
        }
        if (attachments.isNotEmpty()) {
            append(encodeAttachmentBlock(attachments, checkNotNull(attachmentRoot(state()))))
            append("\n\n")
        }
        append(body)
    }

    suspend fun normalizeImages(sessionId: String, refs: List<AttachmentRef>, root: File?): List<ImagePart> {
        if (refs.isEmpty() || root == null) return emptyList()
        if (state().conversationId == sessionId) updateState { it.copy(importingAttachment = true) }
        var failed = false
        val parts = try {
            withContext(ioDispatcher) {
                refs.mapNotNull { ref ->
                    val source = attachmentStore.materialize(ref, root)
                    val normalized = source?.let { runCatching { normalizeImage(it, ref.mime) }.getOrNull() }
                    if (source == null || normalized == null) {
                        failed = true
                        null
                    } else {
                        ImagePart(normalized.data, normalized.mimeType, source.absolutePath)
                    }
                }
            }
        } finally {
            if (state().conversationId == sessionId) updateState { it.copy(importingAttachment = false) }
        }
        if (failed && state().conversationId == sessionId) {
            updateState { it.copy(error = it.error ?: strings().imageFailed) }
        }
        return parts
    }

    private fun syncCurrentSessionDraft(flushImmediately: Boolean) {
        val current = state()
        val sessionId = current.conversationId ?: return
        synchronized(lock) {
            val existing = drafts[sessionId] ?: SessionDraft()
            val updated = existing.copy(
                input = current.input,
                quote = current.quote,
                attachments = current.attachments,
            )
            if (updated.isBlankContent() && updated.scrollAnchor == null) {
                drafts.remove(sessionId)
            } else {
                drafts[sessionId] = updated
                trimLruLocked()
            }
        }
        if (flushImmediately) flushAsync() else schedulePersist()
    }

    private fun schedulePersist() {
        val file = storeFile ?: return
        persistJob?.cancel()
        persistJob = scope.launch(ioDispatcher) {
            delay(PERSIST_DEBOUNCE_MS)
            val payload = encodeSnapshot()
            runCatching { AtomicFileIo.writeTextAtomicallySync(file, payload) }
        }
    }

    private fun flushAsync() {
        val file = storeFile ?: return
        persistJob?.cancel()
        persistJob = scope.launch(ioDispatcher) {
            val payload = encodeSnapshot()
            runCatching { AtomicFileIo.writeTextAtomicallySync(file, payload) }
        }
    }

    private fun trimLruLocked() {
        while (drafts.size > MAX_PERSISTED_DRAFTS) {
            val oldestKey = drafts.keys.firstOrNull() ?: break
            drafts.remove(oldestKey)
        }
    }

    private fun encodeSnapshot(): String {
        val (activeId, entries) = synchronized(lock) {
            activeSessionId to drafts.entries
                .filter { (_, draft) -> !draft.isBlankContent() }
                .map { (id, draft) -> id to draft }
        }
        val root = buildJsonObject {
            put("version", 1)
            if (!activeId.isNullOrBlank()) put("activeSessionId", activeId)
            put(
                "drafts",
                buildJsonObject {
                    entries.forEach { (sessionId, draft) ->
                        put(
                            sessionId,
                            buildJsonObject {
                                put("input", draft.input)
                                draft.quote?.let { q ->
                                    put(
                                        "quote",
                                        buildJsonObject {
                                            put("messageId", q.messageId)
                                            put("text", q.text)
                                        },
                                    )
                                }
                                if (draft.attachments.isNotEmpty()) {
                                    put(
                                        "attachments",
                                        buildJsonArray {
                                            draft.attachments.forEach { ref ->
                                                add(
                                                    buildJsonObject {
                                                        put("id", ref.id)
                                                        put("name", ref.name)
                                                        put("mime", ref.mime)
                                                        put("size", ref.size)
                                                        put("path", ref.path)
                                                        put("kind", ref.kind.name)
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
        }
        return JSON.encodeToString(JsonObject.serializer(), root)
    }

    private fun loadFromDisk() {
        val file = storeFile ?: return
        if (!file.isFile) return
        val parsed = runCatching {
            JSON.parseToJsonElement(file.readText(Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: run {
            AtomicFileIo.quarantineCorruptFile(file)
            return
        }
        val storedActive = (parsed["activeSessionId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val storedDrafts = parsed["drafts"] as? JsonObject
        synchronized(lock) {
            activeSessionId = storedActive
            storedDrafts?.entries?.forEach { (sessionId, value) ->
                val obj = value as? JsonObject ?: return@forEach
                val input = (obj["input"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val quoteObj = obj["quote"] as? JsonObject
                val quote = if (quoteObj != null) {
                    val msgId = (quoteObj["messageId"] as? JsonPrimitive)?.longOrNull
                    val qText = (quoteObj["text"] as? JsonPrimitive)?.contentOrNull
                    if (msgId != null && !qText.isNullOrBlank()) QuotedMessage(msgId, qText) else null
                } else {
                    null
                }
                val attachments = (obj["attachments"] as? JsonArray).orEmpty().mapNotNull { elem ->
                    val aObj = elem as? JsonObject ?: return@mapNotNull null
                    val id = (aObj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val name = (aObj["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val mime = (aObj["mime"] as? JsonPrimitive)?.contentOrNull ?: "application/octet-stream"
                    val size = (aObj["size"] as? JsonPrimitive)?.longOrNull ?: 0L
                    val path = (aObj["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val kindName = (aObj["kind"] as? JsonPrimitive)?.contentOrNull
                    val kind = runCatching { AttachmentKind.valueOf(kindName.orEmpty()) }.getOrDefault(AttachmentKind.OTHER)
                    if (File(path).isAbsolute && !File(path).isFile) return@mapNotNull null
                    AttachmentRef(id = id, name = name, mime = mime, size = size, path = path, kind = kind)
                }
                val draft = SessionDraft(input = input, quote = quote, attachments = attachments)
                if (!draft.isBlankContent()) {
                    drafts[sessionId] = draft
                }
            }
            trimLruLocked()
        }
    }

    private fun SessionDraft.isBlankContent(): Boolean =
        input.isEmpty() && quote == null && attachments.isEmpty()

    private fun quoteExcerpt(text: String): String {
        val plain = markdownToPlainText(text.take(4000))
            .lineSequence()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .take(3)
            .joinToString("\n")
        return if (plain.length <= 240) plain else plain.take(240).trimEnd() + "…"
    }

    companion object {
        private const val DRAFTS_FILE_NAME = "session-drafts.json"
        private const val PERSIST_DEBOUNCE_MS = 350L
        private const val MAX_PERSISTED_DRAFTS = 50
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}

internal fun mergeDroppedInputText(input: String, dropped: List<String>): String {
    val texts = dropped.map { it.trim() }.filter { it.isNotEmpty() }
    if (texts.isEmpty()) return input
    val merged = texts.joinToString("\n\n")
    return if (input.isBlank()) merged else input.trimEnd() + "\n\n" + merged
}
