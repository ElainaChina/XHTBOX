package io.github.whywood.superpi.ui.timers

import io.github.whywood.superpi.R
import io.github.whywood.superpi.runtime.ConversationQueries
import io.github.whywood.superpi.runtime.ConversationSummary
import io.github.whywood.superpi.runtime.NewTimer
import io.github.whywood.superpi.runtime.RuntimeWorkspace
import io.github.whywood.superpi.runtime.SuperHostMode
import io.github.whywood.superpi.runtime.SuperRuntime
import io.github.whywood.superpi.runtime.SuperTimerItem
import io.github.whywood.superpi.runtime.SuperTimerSaveRequest
import io.github.whywood.superpi.runtime.Timer
import io.github.whywood.superpi.runtime.TimerDeliveryException
import io.github.whywood.superpi.runtime.TimerError
import io.github.whywood.superpi.runtime.TimerPatch
import io.github.whywood.superpi.runtime.TimerService
import io.github.whywood.superpi.runtime.TimerTrigger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class TimersUiState(
    val loading: Boolean = true,
    val items: List<Timer> = emptyList(),
    val titles: Map<String, String?> = emptyMap(),
    val query: String = "",
    val editorOpen: Boolean = false,
    val editingId: String? = null,
    val editorDraft: TimerDraft = TimerDraft(),
    val busy: Boolean = false,
    val errorRes: Int? = null,
    val conversations: List<ConversationSummary> = emptyList(),
    val workspaceNames: Map<String, String> = emptyMap(),
) {
    val filtered: List<Timer> get() = filterTimers(items, titles, query)

    val active: List<Timer>
        get() = filtered.filter { it.enabled }
            .sortedWith(compareBy({ it.nextRunAt ?: Long.MAX_VALUE }, { it.name }))

    val inactive: List<Timer>
        get() = filtered.filterNot { it.enabled }.sortedByDescending { it.updatedAt }
}

internal interface TimersDataSource {
    val timers: StateFlow<List<Timer>>

    suspend fun list(): List<Timer>

    suspend fun create(newTimer: NewTimer): Timer

    suspend fun update(id: String, patch: TimerPatch): Timer?

    suspend fun delete(id: String): Boolean

    suspend fun runNow(id: String): Result<Unit>

    suspend fun sessionTitle(sessionId: String): String?

    suspend fun conversations(): List<ConversationSummary>

    suspend fun workspaces(): List<RuntimeWorkspace>
}

internal class TimerServiceDataSource(
    private val service: TimerService,
    private val runtime: ConversationQueries,
    private val superRuntime: SuperRuntime? = null,
    private val superMode: Boolean = false,
) : TimersDataSource {
    private val remoteTimers = MutableStateFlow<List<Timer>>(emptyList())

    private fun isRemoteSuperHost(): Boolean {
        if (!superMode) return false
        val mode = superRuntime?.hostStatus?.value?.mode ?: return false
        return mode != SuperHostMode.LOCAL_STANDALONE && mode != SuperHostMode.LOCAL_HOST
    }

    override val timers: StateFlow<List<Timer>>
        get() = if (isRemoteSuperHost()) remoteTimers else service.timers

    override suspend fun list(): List<Timer> {
        if (!isRemoteSuperHost()) return service.list()
        val list = superRuntime!!.listSuperTimers().map { it.toTimer() }
        remoteTimers.value = list
        return list
    }

    override suspend fun create(newTimer: NewTimer): Timer {
        if (!isRemoteSuperHost()) return service.create(newTimer)
        val req = newTimer.trigger.toSaveRequest(
            name = newTimer.name,
            prompt = newTimer.prompt,
            enabled = newTimer.enabled,
            sessionId = newTimer.sessionId.ifBlank { SuperRuntime.SUPER_THREAD_SESSION_ID },
        )
        val saved = superRuntime!!.saveSuperTimer(null, req)
            ?: throw IllegalStateException("Failed to create Super timer")
        val timer = saved.toTimer()
        remoteTimers.value = (remoteTimers.value.filterNot { it.id == timer.id } + timer)
        return timer
    }

    override suspend fun update(id: String, patch: TimerPatch): Timer? {
        if (!isRemoteSuperHost()) return service.update(id, patch)
        val sr = superRuntime!!
        val saved = if (patch.name == null && patch.prompt == null && patch.trigger == null && patch.enabled != null) {
            sr.toggleSuperTimer(id, patch.enabled!!)
        } else {
            val existing = remoteTimers.value.firstOrNull { it.id == id }
                ?: runCatching { list().firstOrNull { it.id == id } }.getOrNull()
                ?: return null
            val mergedTrigger = patch.trigger ?: existing.trigger
            val req = mergedTrigger.toSaveRequest(
                name = patch.name ?: existing.name,
                prompt = patch.prompt ?: existing.prompt,
                enabled = patch.enabled ?: existing.enabled,
                sessionId = patch.sessionId ?: existing.sessionId,
            )
            sr.saveSuperTimer(id, req)
        } ?: return null
        val timer = saved.toTimer()
        remoteTimers.value = remoteTimers.value.map { if (it.id == id) timer else it }
        return timer
    }

    override suspend fun delete(id: String): Boolean {
        if (!isRemoteSuperHost()) return service.delete(id)
        val deleted = superRuntime!!.deleteSuperTimer(id)
        if (deleted) {
            remoteTimers.value = remoteTimers.value.filterNot { it.id == id }
        }
        return deleted
    }

    override suspend fun runNow(id: String): Result<Unit> {
        if (!isRemoteSuperHost()) return service.runNow(id)
        return runCatching {
            val ok = superRuntime!!.runSuperTimerNow(id)
            if (!ok) throw IllegalStateException("Super timer run failed")
        }
    }

    override suspend fun sessionTitle(sessionId: String): String? {
        if (sessionId == SuperRuntime.SUPER_THREAD_SESSION_ID) return "Orch"
        val workerId = SuperRuntime.parseWorkerSessionId(sessionId)
        if (workerId != null) {
            val worker = superRuntime?.workers?.value?.firstOrNull { it.workerId == workerId }
            return worker?.let { "${it.botName} · ${it.title}" }
        }
        return runtime.sessionTitle(sessionId)
    }

    override suspend fun conversations(): List<ConversationSummary> {
        if (!superMode) return runtime.allSessions()
        val router = ConversationSummary(
            id = SuperRuntime.SUPER_THREAD_SESSION_ID,
            title = "Orch",
            updatedAt = Long.MAX_VALUE,
            filePath = SuperRuntime.SUPER_THREAD_SESSION_ID,
            cwd = SuperRuntime.SUPER_THREAD_SESSION_ID,
        )
        val workerItems = superRuntime?.workers?.value.orEmpty()
            .sortedByDescending { it.updatedAt }
            .map { worker ->
                val sid = SuperRuntime.workerSessionId(worker.workerId)
                ConversationSummary(
                    id = sid,
                    title = worker.title,
                    updatedAt = worker.updatedAt,
                    filePath = sid,
                    cwd = sid,
                )
            }
        return listOf(router) + workerItems
    }

    override suspend fun workspaces(): List<RuntimeWorkspace> {
        if (!superMode) return runtime.workspaces()
        val selfId = superRuntime?.selfDeviceId ?: SuperRuntime.DEFAULT_LOCAL_DEVICE_ID
        return superRuntime?.workers?.value.orEmpty().map { worker ->
            val remote = !worker.isOnDevice(selfId)
            RuntimeWorkspace(
                id = worker.workerId,
                name = if (remote && worker.deviceName.isNotBlank()) "${worker.botName} · ${worker.deviceName}" else worker.botName,
                cwd = SuperRuntime.workerSessionId(worker.workerId),
            )
        }
    }
}

internal class TimersStateHolder(
    private val source: TimersDataSource,
    private val scope: CoroutineScope,
    private val initialConversationId: String? = null,
    private val superMode: Boolean = false,
) {
    private val _state = MutableStateFlow(TimersUiState())
    val state: StateFlow<TimersUiState> = _state.asStateFlow()

    private val refreshLock = Mutex()
    private var observeJob: Job? = null

    private fun matchesMode(timer: Timer): Boolean =
        if (superMode) {
            SuperRuntime.isSuperManagedSessionId(timer.sessionId)
        } else {
            !SuperRuntime.isSuperManagedSessionId(timer.sessionId)
        }

    fun start() {
        if (observeJob != null) return
        observeJob = scope.launch {
            source.timers.collect { items ->
                _state.update { it.copy(items = items.filter(::matchesMode)) }
                resolveTitles()
            }
        }
    }

    suspend fun load() {
        start()
        _state.update { it.copy(loading = true, errorRes = null) }
        try {
            val conversations = source.conversations()
            val workspaces = source.workspaces()
            val remoteCwds = if (superMode) {
                emptySet()
            } else {
                workspaces.filter { workspace -> workspace.remote != null }
                    .mapTo(mutableSetOf()) { workspace -> workspace.cwd }
            }
            val items = source.list().filter(::matchesMode)
            _state.update {
                it.copy(
                    loading = false,
                    items = items,
                    conversations = conversations
                        .filterNot { conversation -> conversation.archived || conversation.cwd in remoteCwds }
                        .sortedByDescending { conversation -> conversation.updatedAt },
                    workspaceNames = workspaces
                        .filter { workspace -> superMode || workspace.remote == null }
                        .associate { workspace -> workspace.cwd to workspace.name },
                )
            }
            resolveTitles()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            _state.update { it.copy(loading = false, errorRes = R.string.chat_reload_failed) }
        }
    }

    suspend fun refresh() {
        if (!refreshLock.tryLock()) {
            refreshLock.withLock { }
            return
        }
        try {
            val items = source.list().filter(::matchesMode)
            _state.update { it.copy(items = items, errorRes = null) }
            resolveTitles()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            _state.update { it.copy(errorRes = R.string.chat_reload_failed) }
        } finally {
            refreshLock.unlock()
        }
    }

    suspend fun retry() {
        if (_state.value.loading || _state.value.items.isEmpty()) load() else refresh()
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun openNew() {
        val preferredId = initialConversationId
            ?: if (superMode) SuperRuntime.SUPER_THREAD_SESSION_ID else null
        val conversation = preferredId?.let { id ->
            _state.value.conversations.firstOrNull { it.id == id }
        } ?: if (superMode) _state.value.conversations.firstOrNull() else null
        _state.update {
            it.copy(
                editorOpen = true,
                editingId = null,
                errorRes = null,
                editorDraft = TimerDraft(
                    sessionId = conversation?.id.orEmpty(),
                    sessionFile = conversation?.filePath.orEmpty(),
                    cwd = conversation?.cwd.orEmpty(),
                    conversationTitle = conversation?.title.orEmpty(),
                ),
            )
        }
    }

    suspend fun openExisting(timer: Timer) {
        val sessionId = timer.sessionId
        val knownTitle = _state.value.titles[sessionId]
        val title = if (sessionId.isNotBlank() && knownTitle == null) {
            runCatching { source.sessionTitle(sessionId) }.getOrNull()
        } else {
            knownTitle
        }
        if (sessionId.isNotBlank() && knownTitle == null) {
            _state.update { it.copy(titles = it.titles + (sessionId to title)) }
        }
        _state.update {
            it.copy(
                editorOpen = true,
                editingId = timer.id,
                errorRes = null,
                editorDraft = TimerDraft.from(timer, title.orEmpty()),
            )
        }
    }

    fun dismissEditor() {
        _state.update { it.copy(editorOpen = false, editingId = null, errorRes = null) }
    }

    suspend fun save(draft: TimerDraft) = mutate(R.string.timer_error_save_failed) {
        val trigger = draft.toTrigger()
        if (draft.id == null) {
            source.create(
                NewTimer(
                    draft.name,
                    draft.prompt,
                    trigger,
                    draft.enabled,
                    draft.sessionId,
                    draft.sessionFile,
                    draft.cwd,
                ),
            )
        } else {
            source.update(
                draft.id,
                TimerPatch(
                    draft.name,
                    draft.prompt,
                    trigger,
                    draft.enabled,
                    draft.sessionId,
                    draft.sessionFile,
                    draft.cwd,
                ),
            )
        }
        _state.update { it.copy(editorOpen = false, editingId = null) }
    }

    suspend fun remove(id: String) = mutate(R.string.timer_error_delete_failed) {
        source.delete(id)
        _state.update { it.copy(editorOpen = false, editingId = null) }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        try {
            source.update(id, TimerPatch(enabled = enabled))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            _state.update { it.copy(errorRes = R.string.timer_error_save_failed) }
        }
    }

    suspend fun runNow(draft: TimerDraft): Boolean {
        val id = draft.id ?: return false
        _state.update { it.copy(busy = true, errorRes = null) }
        var succeeded = false
        try {
            val result = source.runNow(id)
            val error = result.exceptionOrNull()
            if (error == null) {
                succeeded = true
                _state.update { it.copy(editorOpen = false, editingId = null) }
            } else {
                _state.update {
                    it.copy(errorRes = deliveryErrorRes((error as? TimerDeliveryException)?.error))
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            _state.update { it.copy(errorRes = R.string.timer_error_run_failed) }
        } finally {
            _state.update { it.copy(busy = false) }
        }
        return succeeded
    }

    private suspend fun mutate(errorRes: Int, block: suspend () -> Unit) {
        _state.update { it.copy(busy = true, errorRes = null) }
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            _state.update { it.copy(errorRes = errorRes) }
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    private suspend fun resolveTitles() {
        val missing = _state.value.items.asSequence()
            .map { it.sessionId }
            .filter { it.isNotBlank() }
            .toSet() - _state.value.titles.keys
        if (missing.isEmpty()) return
        val loaded = HashMap<String, String?>(missing.size)
        for (id in missing) loaded[id] = runCatching { source.sessionTitle(id) }.getOrNull()
        _state.update { it.copy(titles = it.titles + loaded) }
    }
}

private fun SuperTimerItem.toTimer(): Timer {
    val parsedTrigger = when (triggerType.trim().lowercase()) {
        "once" -> TimerTrigger.Once(
            date = LocalDate.parse(date.orEmpty()),
            time = LocalTime.parse(time.orEmpty()),
        )
        "daily" -> TimerTrigger.Daily(time = LocalTime.parse(time.orEmpty()))
        "weekly" -> TimerTrigger.Weekly(
            days = days.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }.toSet(),
            time = LocalTime.parse(time.orEmpty()),
        )
        "cron" -> TimerTrigger.Cron(cronExpression.orEmpty())
        else -> TimerTrigger.Daily(LocalTime.NOON)
    }
    return Timer(
        id = id,
        name = name,
        prompt = prompt,
        trigger = parsedTrigger,
        enabled = enabled,
        sessionId = sessionId,
        sessionFile = sessionFile,
        cwd = cwd,
        nextRunAt = nextRunAt,
        lastDeliveredAt = lastDeliveredAt,
        lastError = lastError?.let { raw -> runCatching { TimerError.valueOf(raw) }.getOrNull() },
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}

private fun TimerTrigger.toSaveRequest(
    name: String,
    prompt: String,
    enabled: Boolean,
    sessionId: String,
): SuperTimerSaveRequest = when (this) {
    is TimerTrigger.Once -> SuperTimerSaveRequest(
        name = name,
        prompt = prompt,
        triggerType = "once",
        date = date.toString(),
        time = time.toString(),
        enabled = enabled,
        sessionId = sessionId,
    )
    is TimerTrigger.Daily -> SuperTimerSaveRequest(
        name = name,
        prompt = prompt,
        triggerType = "daily",
        time = time.toString(),
        enabled = enabled,
        sessionId = sessionId,
    )
    is TimerTrigger.Weekly -> SuperTimerSaveRequest(
        name = name,
        prompt = prompt,
        triggerType = "weekly",
        days = days.map { it.value }.sorted(),
        time = time.toString(),
        enabled = enabled,
        sessionId = sessionId,
    )
    is TimerTrigger.Cron -> SuperTimerSaveRequest(
        name = name,
        prompt = prompt,
        triggerType = "cron",
        cronExpression = expression,
        enabled = enabled,
        sessionId = sessionId,
    )
}
