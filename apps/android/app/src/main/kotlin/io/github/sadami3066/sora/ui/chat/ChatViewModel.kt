package io.github.sadami3066.sora.ui.chat

import io.github.sadami3066.sora.ui.common.chat.SkillMentions

import io.github.sadami3066.sora.ui.common.chat.extractSkillMentions

import io.github.sadami3066.sora.ui.common.chat.ParsedCommand

import io.github.sadami3066.sora.ui.common.chat.parseChatCommand

import android.content.ComponentCallbacks2
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.sadami3066.sora.conversation.ConversationState
import io.github.sadami3066.sora.conversation.ConversationStore
import io.github.sadami3066.sora.conversation.ConversationStrings
import io.github.sadami3066.sora.data.AttachmentImport
import io.github.sadami3066.sora.data.AttachmentRef
import io.github.sadami3066.sora.data.AttachmentStore
import io.github.sadami3066.sora.data.ImageNormalizer
import io.github.sadami3066.sora.data.NormalizedImage
import io.github.sadami3066.sora.data.SendWhileRunning
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.data.parseAttachmentBlock
import io.github.sadami3066.sora.localmodel.LocalModelManager
import io.github.sadami3066.sora.runtime.AgentRuntime
import io.github.sadami3066.sora.runtime.AssistantRole
import io.github.sadami3066.sora.runtime.CompactionOutcome
import io.github.sadami3066.sora.runtime.ConversationSummary
import io.github.sadami3066.sora.runtime.InputQueueKind
import io.github.sadami3066.sora.runtime.QueuedInput
import io.github.sadami3066.sora.runtime.MessageStatus
import io.github.sadami3066.sora.runtime.ModelConfig
import io.github.sadami3066.sora.runtime.ModelSettings
import io.github.sadami3066.sora.runtime.ProviderDirectory
import io.github.sadami3066.sora.remote.RemoteSessionBrowser
import io.github.sadami3066.sora.runtime.RuntimeEvent
import io.github.sadami3066.sora.runtime.RuntimeWorkspace
import io.github.sadami3066.sora.runtime.SessionJsonlHistoryOps
import io.github.sadami3066.sora.runtime.SessionModelSnapshot
import io.github.sadami3066.sora.runtime.SessionUsage
import io.github.sadami3066.sora.runtime.SkillExpander
import io.github.sadami3066.sora.runtime.SkillSummary
import io.github.sadami3066.sora.runtime.ThinkingLevel
import io.github.sadami3066.sora.runtime.TurnNotice
import io.github.sadami3066.sora.ui.chat.state.AutoRetryController
import io.github.sadami3066.sora.ui.chat.state.ModelController
import io.github.sadami3066.sora.ui.chat.state.SessionListController
import io.github.sadami3066.sora.ui.chat.state.SessionOpener
import io.github.sadami3066.sora.ui.chat.state.WorkspaceController
import io.github.sadami3066.sora.ui.chat.state.chatError
import io.github.sadami3066.sora.ui.common.chat.ChatUiState
import io.github.sadami3066.sora.ui.common.chat.ScrollAnchor
import io.github.sadami3066.sora.ui.common.chat.state.SessionDraftStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatViewModel(
    private val runtime: AgentRuntime,
    private val store: ConversationStore,
    private val providers: ProviderDirectory,
    private val modelConfigStore: ModelSettings,
    private val attachmentStore: AttachmentStore,
    private val prepareRuntime: suspend () -> Unit,
    private val autoRetry: Flow<Boolean> = flowOf(false),
    @Volatile private var uiStrings: ConversationStrings = ConversationStrings.fallback(),
    private val skillExpander: SkillExpander? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val dismissInterruptedQuestions: suspend (String) -> Unit = {},
    private val dismissInterruptedRun: suspend (String) -> Unit = {},
    private val resumeInterruptedRun: suspend (String) -> Boolean = { false },
    private val draftsDir: File? = null,
    private val normalizeImage: suspend (File, String) -> NormalizedImage? = { file, mime ->
        ImageNormalizer.normalize(file, mime)
    },
    private val onLocalModelPersisted: ((workspaceId: String, sessionId: String, model: SessionModelSnapshot) -> Unit)? = null,
    private val ensureLocalModelService: suspend () -> Boolean = { true },
) : ViewModel() {
    private val mutableState = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = mutableState.asStateFlow()
    private val mutableAvailableSkills = MutableStateFlow<List<SkillSummary>>(emptyList())
    val availableSkills: StateFlow<List<SkillSummary>> = mutableAvailableSkills.asStateFlow()

    private val sessionDrafts = SessionDraftStore(
        viewModelScope, ioDispatcher, attachmentStore, normalizeImage,
        state = { mutableState.value },
        strings = { uiStrings },
        updateState = { transform -> mutableState.update(transform) },
        storageDir = draftsDir,
    )
    private val retryController: AutoRetryController = AutoRetryController(
        scope = viewModelScope,
        store = store,
        isActive = { sessionId -> mutableState.value.conversationId == sessionId },
        runtime = runtime,
        enabledFlow = autoRetry,
        canRetry = { message -> uiStrings.canAutoRetry(uiStrings.runErrorKind(message)) },
        awaitSession = { sessionId -> sessionOpener.awaitOpening(sessionId) },
        onBegin = ::retryStarted,
        onActiveError = ::applyRunError,
        onFailure = { sessionId, message -> finishRunError(sessionId, message) },
    )
    private val sessionList: SessionListController = SessionListController(
        runtime = runtime,
        admin = runtime,
        ioDispatcher = ioDispatcher,
        state = { mutableState.value },
        update = { transform -> mutableState.update(transform) },
        store = store,
        strings = { uiStrings },
    )
    private val modelController: ModelController = ModelController(
        runtime = runtime,
        queries = runtime,
        providers = providers,
        settings = modelConfigStore,
        ioDispatcher = ioDispatcher,
        scope = viewModelScope,
        state = { mutableState.value },
        update = { transform -> mutableState.update(transform) },
        onModelChanged = { sessionId, model ->
            store.updateIfPresent(sessionId) { state -> state.copy(sessionModel = model) }
        },
        userFacingError = { message -> chatError(uiStrings, message) },
        switchModelFailedText = { uiStrings.switchModelFailed },
        switchThinkingFailedText = { uiStrings.switchThinkingFailed },
        onModelPersisted = { sessionId, model ->
            val current = mutableState.value
            val workspace = current.workspaces.firstOrNull { it.id == current.currentWorkspaceId }
            if (workspace != null && workspace.remote == null) {
                onLocalModelPersisted?.invoke(workspace.id, sessionId, model)
            }
        },
    )
    private val sessionOpener: SessionOpener = SessionOpener(
        runtime = runtime,
        ioDispatcher = ioDispatcher,
        scope = viewModelScope,
        state = { mutableState.value },
        update = { transform -> mutableState.update(transform) },
        store = store,
        draftFor = { sessionId -> sessionDrafts.restore(sessionId) },
        moveDraft = { from, to -> sessionDrafts.reopen(from, to) },
        applySessionModel = modelController::applySessionModel,
        localizeTitle = { title -> sessionList.localizedTitle(title) },
        refreshSessions = ::refreshSessions,
        userFacingError = { message -> chatError(uiStrings, message) },
        openFailedText = { uiStrings.openConversationFailed },
        newChatFailedText = { uiStrings.newChatFailed },
        startupFailedText = { uiStrings.runtimeStartFailed },
        reloadBusyText = { uiStrings.reloadBusy },
        sessionNotReadyText = { uiStrings.sessionNotReady },
        reloadFailedText = { uiStrings.reloadFailed },
        preferredSessionId = sessionDrafts::persistedActiveSessionId,
        onSessionActivated = sessionDrafts::rememberActiveSession,
    )
    private val workspaceController: WorkspaceController = WorkspaceController(
        runtime = runtime,
        queries = runtime,
        ioDispatcher = ioDispatcher,
        scope = viewModelScope,
        state = { mutableState.value },
        update = { transform -> mutableState.update(transform) },
        selectWorkspace = sessionOpener::selectWorkspace,
        refreshSessions = ::refreshSessions,
        userFacingError = { message -> chatError(uiStrings, message) },
        createWorkspaceFailedText = { uiStrings.createWorkspaceFailed },
    )
    private var observationJob: Job? = null
    private var observedSessionId: String? = null
    private var remoteOpenJob: Job? = null
    private var expanding = false
    private val busyPinned = mutableSetOf<String>()
    private val resumingInterruptedSessions = mutableSetOf<String>()

    init {
        store.setRetryGate(retryController::isRetrying)
        store.onEvict = sessionDrafts::forget
        viewModelScope.launch {
            mutableState.map { it.conversationId }.distinctUntilChanged().collect(::observeConversation)
        }
        viewModelScope.launch {
            runtime.busySessionIds.collect { ids ->
                (ids - busyPinned).forEach(store::pin)
                busyPinned.clear()
                busyPinned += ids
                mutableState.update { it.copy(busySessionIds = ids) }
            }
        }
        viewModelScope.launch {
            store.droppedInputs.collect { dropped ->
                if (dropped.sessionId == mutableState.value.conversationId) {
                    mutableState.update { state ->
                        state.copy(input = sessionDrafts.mergeDroppedInput(state.input, dropped.texts))
                    }
                }
            }
        }
        viewModelScope.launch {
            store.sessionChanges.collect { refreshSessions() }
        }
        viewModelScope.launch {
            store.runFailures.collect { failure ->
                if (failure.sessionId == mutableState.value.conversationId) {
                    val failed = mutableState.value.messages.none { message -> message.status == MessageStatus.FAILED }
                    if (failed) mutableState.update { it.copy(error = uiStrings.runError(failure.message)) }
                }
            }
        }
        viewModelScope.launch {
            store.failures.collect { failure ->
                if (failure.sessionId == mutableState.value.conversationId) {
                    mutableState.update {
                        it.copy(error = chatError(uiStrings, failure.message.ifBlank { uiStrings.requestFailed }))
                    }
                }
            }
        }
        viewModelScope.launch {
            store.lifecycle.collect { scoped ->
                val event = scoped.event
                if (event is RuntimeEvent.ActivityChanged && retryController.onActivityChanged(event.runId)) return@collect
                retryController.onRetryEvent(scoped.sessionId, event)
            }
        }
        launchRuntimeInit()
    }

    private fun launchRuntimeInit() {
        viewModelScope.launch {
            try {
                withContext(ioDispatcher) {
                    prepareRuntime()
                    runtime.ensureStarted()
                }
                val config = modelConfigStore.read()
                if (mutableState.value.providerId.isBlank()) modelController.applyConfig(config)
                sessionOpener.restoreInitialSession()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(
                        ready = true,
                        conversation = it.conversation.copy(loaded = true),
                        error = chatError(uiStrings, error.message ?: uiStrings.runtimeStartFailed),
                    )
                }
            }
        }
    }

    fun updateUiStrings(strings: ConversationStrings) {
        val languageChanged = uiStrings.newChatTitle != strings.newChatTitle ||
            uiStrings.thinking != strings.thinking
        uiStrings = strings
        store.updateStrings(strings)
        if (languageChanged) {
            viewModelScope.launch { refreshSessions() }
        }
    }

    fun requestSessionsRefresh() {
        viewModelScope.launch { refreshSessions() }
    }

    fun refreshModelCatalog() = modelController.refreshModels()

    fun refreshWorkspaces() {
        viewModelScope.launch { refreshSessions() }
    }

    fun onInputChange(value: String) = sessionDrafts.updateInput(value)

    fun refreshAvailableSkills() {
        val cwd = mutableState.value.conversationCwd
        if (cwd.isBlank()) {
            mutableAvailableSkills.value = emptyList()
            return
        }
        viewModelScope.launch {
            val skills = withContext(ioDispatcher) {
                runCatching { skillExpander?.list(cwd) }.getOrNull()
            }.orEmpty()
            if (mutableState.value.conversationCwd == cwd) mutableAvailableSkills.value = skills
        }
    }

    fun quote(messageId: Long, text: String) = sessionDrafts.setQuote(messageId, text)

    fun clearQuote() = sessionDrafts.clearQuote()

    fun attach(uri: Uri) = sessionDrafts.attach(uri)

    internal fun launchAttachmentImport(
        sessionId: String,
        root: File,
        load: suspend () -> AttachmentImport,
    ) = sessionDrafts.importAttachment(sessionId, root, load)

    fun removeAttachment(id: String) = sessionDrafts.removeAttachment(id)

    fun send(sendWhileRunning: SendWhileRunning = SendWhileRunning.STEER) {
        val current = mutableState.value
        if (expanding) return
        if (!current.ready || !current.historyLoaded) {
            mutableState.update { it.copy(error = uiStrings.restoringSession) }
            return
        }
        if (current.conversationId == null) {
            mutableState.update { it.copy(error = uiStrings.sessionNotReady) }
            return
        }
        if (current.switchingConversation || current.importingAttachment) return
        val text = current.input.trim()
        if (text.isEmpty() && current.attachments.isEmpty()) return
        if (current.sending) {
            if (text.startsWith("/")) {
                mutableState.update { it.copy(error = uiStrings.stopBeforeCommand) }
            } else if (sendWhileRunning == SendWhileRunning.QUEUE) {
                submitQueued(InputQueueKind.FOLLOW_UP)
            } else {
                steerNow()
            }
            return
        }
        val isRemoteWorkspace = current.workspaces.firstOrNull { it.id == current.currentWorkspaceId }?.remote != null
        if (!isRemoteWorkspace) {
            when (val parsed = parseChatCommand(text)) {
                is ParsedCommand.Skill -> {
                    expandAndSend(parsed.name, parsed.args)
                    return
                }

                else -> Unit
            }
            val mentions = extractSkillMentions(text)
            if (mentions != null) {
                expandInlineAndSend(mentions)
                return
            }
        }
        // 本地模型发送前先拉起本地服务（镜像 IRIDIS ensureLoaded 语义），就绪后再入队
        val prompt = sessionDrafts.buildPrompt(current.quote, current.attachments, text)
        val imageRefs = sessionDrafts.imageRefs(current.attachments)
        viewModelScope.launch {
            if (!ensureLocalServiceForDefaultModel()) return@launch
            startTurn(prompt = prompt, imageRefs = imageRefs)
        }
    }

    fun steerNow() {
        submitQueued(InputQueueKind.STEER)
    }

    fun followUpNow() {
        submitQueued(InputQueueKind.FOLLOW_UP)
    }

    fun removeQueuedInput(input: QueuedInput) {
        val sessionId = mutableState.value.conversationId ?: return
        val removed = runCatching { store.removeQueuedInput(sessionId, input.kind, input.text) }.getOrDefault(false)
        if (!removed) return
        mutableState.update { state ->
            state.copy(input = sessionDrafts.mergeDroppedInput(state.input, listOf(input.text)))
        }
    }

    fun sendQueuedNow(input: QueuedInput) {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        if (!runCatching { store.removeQueuedInput(sessionId, input.kind, input.text) }.getOrDefault(false)) return
        store.steer(sessionId, input.text)
    }

    fun clearQueuedInputs() {
        val sessionId = mutableState.value.conversationId ?: return
        val dropped = runCatching { store.clearQueuedInputs(sessionId) }.getOrDefault(emptyList())
        mutableState.update { state ->
            state.copy(input = sessionDrafts.mergeDroppedInput(state.input, dropped))
        }
    }

    private fun submitQueued(kind: InputQueueKind) {
        val current = mutableState.value
        if (!current.ready || !current.historyLoaded) {
            mutableState.update { it.copy(error = uiStrings.restoringSession) }
            return
        }
        val sessionId = current.conversationId ?: return
        if (current.switchingConversation || current.importingAttachment) return
        if (!current.sending) {
            send()
            return
        }
        val text = current.input.trim()
        if (text.isEmpty() && current.attachments.isEmpty()) return
        if (text.startsWith("/")) {
            mutableState.update { it.copy(error = uiStrings.stopBeforeCommand) }
            return
        }
        val root = sessionDrafts.attachmentRoot(current)
        val imageRefs = sessionDrafts.imageRefs(current.attachments)
        if (imageRefs.isNotEmpty() && root == null) {
            mutableState.update { it.copy(error = uiStrings.preparingSession) }
            return
        }
        val draftInput = current.input
        val draftQuote = current.quote
        val draftAttachments = current.attachments
        val prompt = sessionDrafts.buildPrompt(draftQuote, draftAttachments, text)
        mutableState.update {
            it.copy(input = "", quote = null, attachments = emptyList(), error = null)
        }
        sessionDrafts.clearDraft(sessionId)
        viewModelScope.launch {
            try {
                val images = sessionDrafts.normalizeImages(sessionId, imageRefs, root)
                sessionOpener.awaitOpening(sessionId)
                store.submitQueuedAwait(
                    sessionId = sessionId,
                    prompt = prompt,
                    images = images,
                    followUp = kind == InputQueueKind.FOLLOW_UP,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { state ->
                    if (state.conversationId != sessionId) {
                        state
                    } else {
                        state.copy(
                            input = if (state.input.isBlank()) draftInput else state.input,
                            quote = state.quote ?: draftQuote,
                            attachments = if (state.attachments.isEmpty()) draftAttachments else state.attachments,
                            error = chatError(uiStrings, error.message ?: uiStrings.requestFailed),
                        )
                    }
                }
            }
        }
    }

    fun retry(messageId: Long) {
        retryController.manualRetry(mutableState.value, messageId)
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun retryCurrentSession() {
        val current = mutableState.value
        mutableState.update { it.copy(error = null) }
        val sessionId = current.conversationId
        if (!current.ready || sessionId == null) {
            launchRuntimeInit()
        } else {
            sessionOpener.openConversationById(sessionId)
        }
    }

    private fun retryStarted(sessionId: String) {
        if (mutableState.value.conversationId != sessionId) return
        mutableState.update { it.copy(error = null) }
    }

    private fun applyRunError(sessionId: String, reduced: ConversationState, error: String?) {
        if (mutableState.value.conversationId != sessionId) return
        mutableState.update { it.copy(conversation = reduced, error = error ?: it.error) }
    }

    fun dismissInterruptedCurrentSession() {
        val sessionId = mutableState.value.conversationId ?: return
        dismissInterruptedNotice(sessionId)
    }

    fun resumeInterruptedCurrentSession() {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        if (current.sending || current.switchingConversation || sessionId in resumingInterruptedSessions) return
        resumingInterruptedSessions += sessionId
        store.updateIfPresent(sessionId) { state ->
            state.copy(messages = state.messages.filterNot { message -> message.notice.isInterruptedNotice() })
        }
        mutableState.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                ignoreFailure { dismissInterruptedQuestions(sessionId) }
                val started = withContext(ioDispatcher) { resumeInterruptedRun(sessionId) }
                if (!started) {
                    ignoreFailure { dismissInterruptedRun(sessionId) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (mutableState.value.conversationId == sessionId) {
                    mutableState.update {
                        it.copy(error = chatError(uiStrings, error.message ?: uiStrings.requestFailed))
                    }
                }
            } finally {
                resumingInterruptedSessions -= sessionId
            }
        }
    }

    private fun dismissInterruptedNotice(sessionId: String) {
        store.updateIfPresent(sessionId) { state ->
            state.copy(messages = state.messages.filterNot { message -> message.notice.isInterruptedNotice() })
        }
        viewModelScope.launch {
            ignoreFailure { dismissInterruptedQuestions(sessionId) }
            ignoreFailure { dismissInterruptedRun(sessionId) }
        }
    }

    private suspend fun ignoreFailure(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Unit
        }
    }

    /**
     * 发送前确保默认模型为本地模型时本地服务已运行（镜像 IRIDIS ensureLoaded 语义）。
     * 服务就绪返回 true；拉起超时（XHT-USE-0303）时把错误呈现给对话并返回 false。
     */
    private suspend fun ensureLocalServiceForDefaultModel(): Boolean {
        val providerId = mutableState.value.providerId.ifBlank {
            runCatching { modelConfigStore.read().providerId }.getOrDefault("")
        }
        if (providerId != LocalModelManager.LOCAL_PROVIDER_ID) return true
        if (LocalModelManager.serverRunning.value) return true
        val started = ensureLocalModelService()
        if (!started) {
            AppLog.error(
                LogEvent.Module.SYS,
                "XHT-USE-0303",
                "本地模型服务启动超时",
                mapOf("服务商" to providerId),
            )
            mutableState.update { it.copy(error = uiStrings.localServiceTimeout) }
        }
        return started
    }

    private fun startTurn(
        prompt: String,
        titleSeed: String = prompt,
        imageRefs: List<AttachmentRef> = emptyList(),
    ) {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        val root = sessionDrafts.attachmentRoot(current)
        if (imageRefs.isNotEmpty() && root == null) {
            mutableState.update { it.copy(error = uiStrings.preparingSession) }
            return
        }
        retryController.clear(sessionId)
        dismissInterruptedNotice(sessionId)
        val title = if (sessionList.isDefaultChatTitle(current.conversationTitle)) {
            sessionList.titleFrom(titleSeed)
        } else {
            current.conversationTitle
        }
        val sent = store.send(
            sessionId = sessionId,
            prompt = prompt,
            title = title,
            prepareImages = { sessionDrafts.normalizeImages(sessionId, imageRefs, root) },
        )
        if (!sent) return
        io.github.sadami3066.sora.data.log.Telemetry.track(
            io.github.sadami3066.sora.data.log.Telemetry.Event.CHAT_SEND,
            mapOf(
                "图片数" to imageRefs.size.toString(),
                "提示长度" to when {
                    prompt.length < 200 -> "<200"
                    prompt.length < 2000 -> "200-2000"
                    else -> ">2000"
                },
            ),
        )
        mutableState.update {
            it.copy(
                conversation = store.peek(sessionId) ?: it.conversation,
                input = "",
                quote = null,
                attachments = emptyList(),
                error = null,
            )
        }
        sessionDrafts.clearDraft(sessionId)
    }

    private fun expandAndSend(name: String, args: String) {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        expanding = true
        mutableState.update { it.copy(conversation = it.conversation.copy(sending = true), error = null) }
        viewModelScope.launch {
            try {
                val expansion = withContext(ioDispatcher) {
                    skillExpander?.expand(current.conversationCwd, name, args)
                }
                if (mutableState.value.conversationId != sessionId) return@launch
                if (expansion == null) {
                    mutableState.update {
                        it.copy(conversation = it.conversation.copy(sending = false), error = uiStrings.skillMissing(name))
                    }
                    return@launch
                }
                if (!ensureLocalServiceForDefaultModel()) return@launch
                startTurn(
                    prompt = sessionDrafts.buildPrompt(current.quote, current.attachments, expansion.prompt),
                    titleSeed = args.trim().ifBlank { expansion.name },
                    imageRefs = sessionDrafts.imageRefs(current.attachments),
                )
            } finally {
                expanding = false
            }
        }
    }

    private fun expandInlineAndSend(mentions: SkillMentions) {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        expanding = true
        mutableState.update { it.copy(conversation = it.conversation.copy(sending = true), error = null) }
        viewModelScope.launch {
            try {
                val expansions = withContext(ioDispatcher) {
                    mentions.names.map { name -> skillExpander?.expand(current.conversationCwd, name, "") }
                }
                if (mutableState.value.conversationId != sessionId) return@launch
                val missing = mentions.names.getOrNull(expansions.indexOfFirst { it == null })
                if (missing != null) {
                    mutableState.update {
                        it.copy(conversation = it.conversation.copy(sending = false), error = uiStrings.skillMissing(missing))
                    }
                    return@launch
                }
                val prompt = buildString {
                    expansions.forEachIndexed { index, expansion ->
                        if (index > 0) append("\n\n")
                        append(expansion?.prompt.orEmpty())
                    }
                    val body = mentions.text.trim()
                    if (body.isNotEmpty()) {
                        if (isNotEmpty()) append("\n\n")
                        append(body)
                    }
                }
                if (!ensureLocalServiceForDefaultModel()) return@launch
                startTurn(
                    prompt = sessionDrafts.buildPrompt(current.quote, current.attachments, prompt),
                    titleSeed = mentions.text.trim().ifBlank { expansions.firstOrNull()?.name.orEmpty() },
                    imageRefs = sessionDrafts.imageRefs(current.attachments),
                )
            } finally {
                expanding = false
            }
        }
    }

    fun stop() {
        val sessionId = mutableState.value.conversationId ?: return
        retryController.clear(sessionId)
        val dropped = store.stop(sessionId)
        mutableState.update { state ->
            state.copy(input = sessionDrafts.mergeDroppedInput(state.input, dropped))
        }
    }

    fun onAppForeground() {
        store.onAppForeground()
    }

    fun updateScrollAnchor(sessionId: String, index: Int, offset: Int, atBottom: Boolean = false) =
        sessionDrafts.updateAnchor(sessionId, index, offset, atBottom)

    fun scrollAnchorFor(sessionId: String): ScrollAnchor? = sessionDrafts.anchor(sessionId)

    fun onTrimMemory(level: Int) {
        if (level != ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW &&
            level != ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            return
        }
        val keep = setOfNotNull(mutableState.value.conversationId) + mutableState.value.busySessionIds
        store.evictUnpinned(keep)
        sessionDrafts.retainOnly(keep)
    }

    suspend fun reloadSession(): Result<Unit> = sessionOpener.reloadSession()

    private var historyMutationInFlight = false

    fun rewindToUserMessage(messageId: Long, onResult: ((Boolean) -> Unit)? = null) {
        if (historyMutationInFlight) {
            onResult?.invoke(false)
            return
        }
        val current = mutableState.value
        val sessionId = current.conversationId ?: run {
            onResult?.invoke(false)
            return
        }
        val workspace = current.workspaces.firstOrNull { it.id == current.currentWorkspaceId }
        if (workspace?.remote != null || current.sending || current.reloading || current.switchingConversation) {
            onResult?.invoke(false)
            return
        }
        val userMessages = current.messages.filter {
            it.role == AssistantRole.USER && it.notice == null && it.summary == null && it.customType == null
        }
        val targetUserTurnIndex = userMessages.indexOfFirst { it.id == messageId }
        if (targetUserTurnIndex < 0) {
            onResult?.invoke(false)
            return
        }
        val restoredText = extractEditablePrompt(userMessages[targetUserTurnIndex].text)
        historyMutationInFlight = true
        viewModelScope.launch {
            val outcome = try {
                runCatching {
                    val summary = withContext(ioDispatcher) {
                        (current.conversations + current.archivedConversations).firstOrNull { it.id == sessionId }
                            ?: runtime.allSessions().firstOrNull { it.id == sessionId }
                            ?: runtime.archivedSessions().firstOrNull { it.id == sessionId }
                    } ?: return@runCatching false
                    if (summary.filePath.isBlank()) return@runCatching false
                    val file = File(summary.filePath)
                    val truncated = withContext(ioDispatcher) {
                        if (!SessionJsonlHistoryOps.hasUserTurnAtIndex(file, targetUserTurnIndex)) {
                            return@withContext false
                        }
                        runCatching { runtime.stop(sessionId) }
                        runCatching { runtime.closeSessionWithoutMemory(sessionId) }
                        val ok = SessionJsonlHistoryOps.truncateBeforeUserTurn(file, targetUserTurnIndex)
                        runtime.openSession(file.absolutePath, summary.cwd)
                        ok
                    }
                    if (!truncated) return@runCatching false
                    val resolved = store.reopen(sessionId, sessionList.localizedTitle(summary.title))
                    if (mutableState.value.conversationId == sessionId) {
                        mutableState.update {
                            it.copy(
                                conversation = resolved,
                                input = restoredText,
                                quote = null,
                                attachments = emptyList(),
                                error = null,
                            )
                        }
                        modelController.applySessionModel(resolved.sessionModel)
                    }
                    refreshSessions()
                    true
                }.getOrDefault(false)
            } finally {
                historyMutationInFlight = false
            }
            onResult?.invoke(outcome)
        }
    }

    fun forkFromMessage(messageId: Long, forkSuffix: String, onResult: ((Boolean) -> Unit)? = null) {
        if (historyMutationInFlight) {
            onResult?.invoke(false)
            return
        }
        val current = mutableState.value
        val sessionId = current.conversationId ?: run {
            onResult?.invoke(false)
            return
        }
        val workspace = current.workspaces.firstOrNull { it.id == current.currentWorkspaceId }
        if (workspace?.remote != null || current.sending || current.reloading || current.switchingConversation) {
            onResult?.invoke(false)
            return
        }
        val targetPosition = current.messages.indexOfFirst { it.id == messageId }
        if (targetPosition < 0) {
            onResult?.invoke(false)
            return
        }
        val userTurnsUpToTarget = current.messages
            .take(targetPosition + 1)
            .count { it.role == AssistantRole.USER && it.notice == null && it.summary == null && it.customType == null }
        val upToUserTurn = (userTurnsUpToTarget - 1).coerceAtLeast(0)
        historyMutationInFlight = true
        viewModelScope.launch {
            val outcome = try {
                runCatching {
                    val summary = withContext(ioDispatcher) {
                        (current.conversations + current.archivedConversations).firstOrNull { it.id == sessionId }
                            ?: runtime.allSessions().firstOrNull { it.id == sessionId }
                            ?: runtime.archivedSessions().firstOrNull { it.id == sessionId }
                    } ?: return@runCatching false
                    if (summary.filePath.isBlank()) return@runCatching false
                    val sourceFile = File(summary.filePath)
                    if (!sourceFile.isFile || sourceFile.parentFile == null) return@runCatching false
                    val forkId = UUID.randomUUID().toString()
                    val forkFile = File(sourceFile.parentFile, "$forkId.jsonl")
                    val baseTitle = sessionList.localizedTitle(summary.title).ifBlank { uiStrings.newChatTitle }
                    val cleanSuffix = forkSuffix.trim().ifEmpty { "Fork" }
                    val forkTitle = "$baseTitle ($cleanSuffix)"
                    val opened = withContext(ioDispatcher) {
                        val created = SessionJsonlHistoryOps.forkSessionFile(
                            sourceFile = sourceFile,
                            targetFile = forkFile,
                            upToUserTurn = upToUserTurn,
                            newSessionId = forkId,
                            cwd = summary.cwd,
                        )
                        if (!created) return@withContext null
                        val session = runtime.openSession(forkFile.absolutePath, summary.cwd)
                        runCatching { runtime.renameSession(session.sessionId, forkTitle) }
                        session
                    } ?: return@runCatching false
                    refreshSessions()
                    val forkSummary = (mutableState.value.conversations + mutableState.value.archivedConversations)
                        .firstOrNull { it.id == opened.sessionId }
                        ?: ConversationSummary(
                            id = opened.sessionId,
                            title = forkTitle,
                            updatedAt = System.currentTimeMillis(),
                            filePath = opened.filePath ?: forkFile.absolutePath,
                            cwd = opened.cwd,
                        )
                    rememberDraft()
                    sessionOpener.switchToSummary(forkSummary)
                    true
                }.getOrDefault(false)
            } finally {
                historyMutationInFlight = false
            }
            onResult?.invoke(outcome)
        }
    }

    private fun extractEditablePrompt(rawText: String): String {
        val withoutAttachments = parseAttachmentBlock(rawText).text.trim()
        if (!withoutAttachments.startsWith("> ")) return withoutAttachments
        val splitAt = withoutAttachments.indexOf("\n\n")
        return if (splitAt >= 0) withoutAttachments.substring(splitAt + 2).trim() else withoutAttachments
    }

    fun newSession(workspaceId: String, initialInput: String = "") {
        cancelRemoteSessionSync()
        rememberDraft()
        sessionOpener.newSession(workspaceId, initialInput)
    }

    fun openConversationById(id: String) {
        cancelRemoteSessionSync()
        rememberDraft()
        sessionOpener.openConversationById(id)
    }

    fun selectWorkspace(workspaceId: String) {
        cancelRemoteSessionSync()
        rememberDraft()
        sessionOpener.selectWorkspace(workspaceId)
    }

    fun openRemoteMirrorSession(
        workspace: RuntimeWorkspace,
        sessionTitle: String,
        errorFallback: String,
        loadSession: suspend () -> RemoteSessionOpenResult,
    ) {
        cancelRemoteSessionSync()
        rememberDraft()
        val previous = mutableState.value
        mutableState.update {
            it.copy(
                currentWorkspaceId = workspace.id,
                conversationId = null,
                conversationCwd = workspace.cwd,
                conversation = ConversationState(title = sessionTitle.ifBlank { uiStrings.newChatTitle }),
                switchingConversation = true,
                input = "",
                quote = null,
                attachments = emptyList(),
                error = null,
                importingAttachment = false,
            )
        }
        remoteOpenJob = viewModelScope.launch {
            try {
                when (val result = withContext(ioDispatcher) { loadSession() }) {
                    is RemoteSessionOpenResult.Success -> {
                        sessionOpener.switchToSummary(result.summary)
                    }

                    is RemoteSessionOpenResult.Failure -> {
                        mutableState.update {
                            it.copy(
                                currentWorkspaceId = previous.currentWorkspaceId,
                                conversationId = previous.conversationId,
                                conversationCwd = previous.conversationCwd,
                                conversation = previous.conversation,
                                input = previous.input,
                                quote = previous.quote,
                                attachments = previous.attachments,
                                switchingConversation = false,
                                error = result.message.ifBlank { errorFallback },
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(
                        currentWorkspaceId = previous.currentWorkspaceId,
                        conversationId = previous.conversationId,
                        conversationCwd = previous.conversationCwd,
                        conversation = previous.conversation,
                        input = previous.input,
                        quote = previous.quote,
                        attachments = previous.attachments,
                        switchingConversation = false,
                        error = chatError(uiStrings, error.message ?: errorFallback),
                    )
                }
            }
        }
    }

    private fun cancelRemoteSessionSync() {
        remoteOpenJob?.cancel()
        remoteOpenJob = null
    }

    fun createWorkspace(
        name: String,
        directory: String? = null,
        avatar: String? = null,
        intro: String? = null,
        onCreated: () -> Unit = {},
    ) = workspaceController.create(name, directory, avatar, intro, onCreated)

    fun renameWorkspace(workspaceId: String, name: String) = workspaceController.rename(workspaceId, name)

    fun updateWorkspaceProfile(workspaceId: String, avatar: String?, intro: String?) =
        workspaceController.updateProfile(workspaceId, avatar, intro)

    fun updateWorkspaceDefaultModel(workspaceId: String, model: ModelConfig?) =
        workspaceController.updateDefaultModel(workspaceId, model)

    fun deleteWorkspace(workspaceId: String, onDeleted: () -> Unit = {}) =
        workspaceController.delete(workspaceId, onDeleted)

    suspend fun loadWorkspaceSessionCount(workspaceId: String): Int = sessionList.sessionCount(workspaceId)

    suspend fun loadSearchSessions(): List<SessionSearchHit> = sessionList.search()

    fun openConversation(id: String) {
        cancelRemoteSessionSync()
        rememberDraft()
        sessionOpener.openConversation(id)
    }

    fun setModel(modelId: String) = modelController.setModel(modelId)

    fun setProvider(providerId: String) = modelController.setProvider(providerId)

    fun setThinkingLevel(level: ThinkingLevel) = modelController.setThinkingLevel(level)

    fun updateSessionUsage(sessionId: String, usage: SessionUsage?) {
        store.updateIfPresent(sessionId) { state -> state.copy(usage = usage) }
    }

    fun adoptConfiguredModel(config: ModelConfig) = modelController.adoptConfiguredModel(config)

    fun compactContext() {
        val current = mutableState.value
        if (!current.ready || !current.historyLoaded) return
        val sessionId = current.conversationId ?: return
        if (current.sending || current.switchingConversation || current.compacting) return
        mutableState.update { it.copy(compacting = true, error = null) }
        viewModelScope.launch {
            val outcome = try {
                runtime.compact(sessionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                CompactionOutcome.Failed(error.message)
            }
            mutableState.update { it.copy(compacting = false) }
            when (outcome) {
                is CompactionOutcome.Done -> {
                    try {
                        store.reopen(sessionId, store.peek(sessionId)?.title)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (mutableState.value.conversationId == sessionId) {
                            mutableState.update { it.copy(error = chatError(uiStrings, error.message ?: uiStrings.compactionFailed)) }
                        }
                    }
                }

                CompactionOutcome.Empty -> showCommandError(uiStrings.nothingToCompact, sessionId)
                CompactionOutcome.Busy -> showCommandError(uiStrings.compactionBusy, sessionId)
                CompactionOutcome.Unavailable -> showCommandError(uiStrings.compactionUnavailable, sessionId)
                is CompactionOutcome.Failed -> showCommandError(uiStrings.runError(outcome.message), sessionId)
            }
        }
    }

    fun showCommandError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    private fun showCommandError(message: String, sessionId: String) {
        if (mutableState.value.conversationId == sessionId) {
            mutableState.update { it.copy(error = message) }
        }
    }

    fun toggleStep(messageId: Long, stepId: Long) {
        val sessionId = mutableState.value.conversationId ?: return
        store.toggleStep(sessionId, messageId, stepId)
    }

    fun renameSession(id: String, title: String) {
        viewModelScope.launch {
            runCatching { runtime.renameSession(id, title) }
            refreshSessions()
        }
    }

    fun setSessionPinned(id: String, pinned: Boolean) {
        viewModelScope.launch {
            runCatching { runtime.setSessionPinned(id, pinned) }
            refreshSessions()
        }
    }

    fun setSessionArchived(id: String, archived: Boolean) {
        viewModelScope.launch {
            runCatching { runtime.setSessionArchived(id, archived) }
            refreshSessions()
        }
    }

    fun setSessionMemoryExcluded(id: String, excluded: Boolean) {
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { runtime.setSessionMemoryExcluded(id, excluded) } }
            refreshSessions()
        }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch {
            val wasActive = mutableState.value.conversationId == id
            if (wasActive) {
                store.stop(id)
                store.evict(id)
            }
            runCatching { withContext(ioDispatcher) { runtime.deleteSession(id) } }
            if (wasActive) {
                val workspaceId = mutableState.value.currentWorkspaceId
                val sessions = withContext(ioDispatcher) { runtime.sessions(workspaceId) }
                val next = sessions.firstOrNull()
                if (next != null) sessionOpener.switchToSummary(next) else sessionOpener.createSession(workspaceId)
            } else {
                refreshSessions()
            }
        }
    }

    fun deleteRemoteMirrorSession(workspaceId: String, peerSessionId: String) {
        viewModelScope.launch {
            val mirror = withContext(ioDispatcher) {
                RemoteSessionBrowser.findMirrorByPeerSession(runtime.sessions(workspaceId), peerSessionId)
            } ?: return@launch
            val wasActive = mutableState.value.conversationId == mirror.id
            if (wasActive) {
                store.stop(mirror.id)
                store.evict(mirror.id)
            }
            runCatching { withContext(ioDispatcher) { runtime.deleteSession(mirror.id) } }
            if (wasActive) {
                val next = withContext(ioDispatcher) { runtime.sessions(workspaceId).firstOrNull() }
                if (next != null) {
                    sessionOpener.switchToSummary(next)
                } else {
                    val workspaces = withContext(ioDispatcher) { runtime.workspaces() }
                    val fallback = workspaces.firstOrNull { it.isHome } ?: workspaces.firstOrNull { it.remote == null }
                    if (fallback != null) {
                        sessionOpener.selectWorkspace(fallback.id)
                    } else {
                        refreshSessions()
                    }
                }
            } else {
                refreshSessions()
            }
        }
    }

    fun renameRemoteMirrorSession(workspaceId: String, peerSessionId: String, title: String) {
        viewModelScope.launch {
            val mirror = withContext(ioDispatcher) {
                RemoteSessionBrowser.findMirrorByPeerSession(runtime.sessions(workspaceId), peerSessionId)
            } ?: return@launch
            runCatching { runtime.renameSession(mirror.id, title) }
            refreshSessions()
        }
    }

    fun setRemoteMirrorPinned(workspaceId: String, peerSessionId: String, pinned: Boolean) {
        viewModelScope.launch {
            val mirror = withContext(ioDispatcher) {
                RemoteSessionBrowser.findMirrorByPeerSession(runtime.sessions(workspaceId), peerSessionId)
            } ?: return@launch
            runCatching { runtime.setSessionPinned(mirror.id, pinned) }
            refreshSessions()
        }
    }

    fun setRemoteMirrorArchived(workspaceId: String, peerSessionId: String, archived: Boolean) {
        if (archived) {
            deleteRemoteMirrorSession(workspaceId, peerSessionId)
            return
        }
        viewModelScope.launch {
            val mirror = withContext(ioDispatcher) {
                RemoteSessionBrowser.findMirrorByPeerSession(runtime.sessions(workspaceId), peerSessionId)
            } ?: return@launch
            runCatching { runtime.setSessionArchived(mirror.id, false) }
            refreshSessions()
        }
    }

    fun onRemoteMirrorsPruned(workspaceId: String, deletedMirrorIds: List<String>) {
        if (deletedMirrorIds.isEmpty()) return
        val deletedSet = deletedMirrorIds.toSet()
        viewModelScope.launch {
            val activeId = mutableState.value.conversationId
            val wasActive = activeId != null && activeId in deletedSet
            deletedMirrorIds.forEach { id ->
                if (id == activeId) store.stop(id)
                store.evict(id)
            }
            if (wasActive) {
                sessionOpener.createSession(workspaceId)
            }
            refreshSessions()
        }
    }

    fun deleteRemoteMirrorById(mirrorSessionId: String, workspaceId: String) {
        viewModelScope.launch {
            val wasActive = mutableState.value.conversationId == mirrorSessionId
            if (wasActive) {
                store.stop(mirrorSessionId)
            }
            store.evict(mirrorSessionId)
            runCatching { withContext(ioDispatcher) { runtime.deleteSession(mirrorSessionId) } }
            if (wasActive) {
                sessionOpener.createSession(workspaceId)
            }
            refreshSessions()
        }
    }

    fun reloadHydratedRemoteSession(sessionId: String, title: String?) {
        viewModelScope.launch {
            val current = mutableState.value
            if (current.conversationId != sessionId || current.sending || current.switchingConversation) return@launch
            val summary = withContext(ioDispatcher) {
                (current.conversations + current.archivedConversations).firstOrNull { it.id == sessionId }
                    ?: runtime.allSessions().firstOrNull { it.id == sessionId }
            } ?: return@launch
            withContext(ioDispatcher) {
                runCatching { runtime.openSession(summary.filePath, summary.cwd) }
            }
            val resolved = runCatching {
                store.reopen(sessionId, sessionList.localizedTitle(title ?: summary.title))
            }.getOrNull() ?: return@launch
            if (mutableState.value.conversationId == sessionId) {
                mutableState.update { it.copy(conversation = resolved, error = null) }
            }
            refreshSessions()
        }
    }

    fun onRemoteBotDeleted(workspaceId: String) {
        viewModelScope.launch {
            if (mutableState.value.currentWorkspaceId == workspaceId) {
                val workspaces = withContext(ioDispatcher) { runtime.workspaces() }
                val fallback = workspaces.firstOrNull { it.isHome && it.id != workspaceId }
                    ?: workspaces.firstOrNull { it.id != workspaceId }
                if (fallback != null) {
                    sessionOpener.selectWorkspace(fallback.id)
                }
            }
            refreshSessions()
        }
    }

    override fun onCleared() {
        rememberDraft()
        sessionDrafts.flushNow()
        cancelRemoteSessionSync()
        observationJob?.cancel()
        observedSessionId?.takeIf { it !in busyPinned }?.let(store::unpin)
        observedSessionId = null
        super.onCleared()
    }

    private fun observeConversation(sessionId: String?) {
        if (sessionId == observedSessionId) return
        val previous = observedSessionId
        observedSessionId = sessionId
        observationJob?.cancel()
        observationJob = null
        if (sessionId == null) {
            previous?.takeIf { it !in busyPinned }?.let(store::unpin)
            mutableState.update { state ->
                if (state.switchingConversation) state else state.copy(conversation = ConversationState())
            }
            return
        }
        store.pin(sessionId)
        previous?.takeIf { it != sessionId && it !in busyPinned }?.let(store::unpin)
        observationJob = viewModelScope.launch {
            store.observe(sessionId).collect { conversation ->
                mutableState.update { state ->
                    if (state.conversationId != sessionId) {
                        state
                    } else {
                        state.copy(
                            conversation = conversation,
                            switchingConversation = if (conversation.loaded) false else state.switchingConversation,
                            importingAttachment = if (conversation.loaded) false else state.importingAttachment,
                        )
                    }
                }
            }
        }
    }

    private fun rememberDraft() {
        val current = mutableState.value
        val sessionId = current.conversationId ?: return
        sessionDrafts.remember(sessionId, current)
    }

    private fun TurnNotice?.isInterruptedNotice(): Boolean =
        this is TurnNotice.InterruptedQuestions || this is TurnNotice.InterruptedRun

    private fun finishRunError(sessionId: String, message: String?) {
        retryController.finishRunError(sessionId, message, uiStrings)
    }

    private suspend fun refreshSessions() = sessionList.refresh()

    private fun applySessionModel(model: SessionModelSnapshot?) = modelController.applySessionModel(model)
}

sealed interface RemoteSessionOpenResult {
    data class Success(
        val summary: ConversationSummary,
    ) : RemoteSessionOpenResult

    data class Failure(val message: String) : RemoteSessionOpenResult
}
