@file:Suppress("TooManyFunctions")

package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.util.EditedImageKindPrefix
import io.github.aequicor.heartbeat.features.aistudio.domain.util.editedPngKind
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.AttachmentTransferException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSourceSnapshot
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.EditedImageCopySaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.DiagramSourceSaveException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.DiagramSourceRevision
import io.github.aequicor.heartbeat.features.aistudio.domain.model.EditedCopyContent
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramCopyUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramSourceUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveEditedImageCopyUseCase

import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpConnectionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.StudioRepositoryException
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ProjectsSessionsInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.SessionBootstrapInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ReadSubagentHistoryUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.FindPromptReferencesUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.Project
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.FileLinkPath
import io.github.aequicor.heartbeat.features.aistudio.domain.model.attachmentLinkPreviewLimit
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectsSessionsChange
import io.github.aequicor.heartbeat.features.aistudio.domain.model.Session
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionBootstrapResult
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionWorkState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.HtmlPreviewState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Activity
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Anchor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.NavigationStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.SessionBootstrapState
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsState
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsStore
import io.github.aequicor.heartbeat.features.aistudio.presentation.projectssessions.ProjectsSessionsStoreImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatPrompt
import io.github.aequicor.heartbeat.features.aistudio.domain.model.HtmlWidgetTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Selection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.Throws as Throwable
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsAction.Panel as PanelAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsAction.Project as ProjectAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsAction.Session as SessionAction
import kotlinx.serialization.json.Json

/** Workspace commands and mock events are serialized on the component's background scope. */
internal class DefaultAiStudioStore(
    private val preferences: PreferencesStore,
    private val scope: CoroutineScope,
    private val catalog: ProjectsSessionsInteractor? = null,
    private val persistence: StudioWorkspaceStorage? = null,
    private val catalogChanges: SharedFlow<ProjectsSessionsChange>? = null,
    private val sessionBootstrap: SessionBootstrapInteractor? = null,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val turnInteractor: ChatTurnInteractor? = null,
    private val importAttachment: ImportChatAttachmentUseCase? = null,
    private val findPromptReferences: FindPromptReferencesUseCase? = null,
    private val attachmentReferences: AttachmentReferenceResolver? = null,
    private val imageLoader: DraftAttachmentImageLoader? = null,
    private val saveEditedImageCopy: SaveEditedImageCopyUseCase? = null,
    private val readSubagentHistory: ReadSubagentHistoryUseCase? = null,
    private val previousClose: Job? = null,
    private val saveDiagramSource: SaveDiagramSourceUseCase? = null,
    private val saveDiagramCopy: SaveDiagramCopyUseCase? = null,
    markdownInteractor: MarkdownViewerInteractor? = null,
) : AiStudioStore {

    override val projectsSessionsStore: ProjectsSessionsStore? = catalog?.let {
        ProjectsSessionsStoreImpl(it, catalogChanges ?: emptyFlow(), scope)
    }

    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val saveRequests = Channel<Unit>(Channel.CONFLATED)
    private val saveRetryRequests = Channel<Unit>(Channel.CONFLATED)
    private val snapshots = WorkspaceSnapshots(preferences, persistence, useMockWorkspace = catalog == null)
    private val screen = MutableStateFlow(AiStudioScreenState(
        fileChoices = if (importAttachment == null) AuroraMock.inputs else emptyList(),
        allowsFileImport = importAttachment != null,
    ))
    private val enginePicker = sessionBootstrap?.let {
        BootstrapEnginePicker(it, scope, defaultDispatcher, screen, ::enqueue, ::configurationApplied, ::configurationLabels)
    }
    private val remoteTurns = turnInteractor?.let { RemoteChatTurns(it, scope, defaultDispatcher, ::enqueue) }
    private val promptReferenceSearch = findPromptReferences?.let {
        PromptReferenceSearch(it, attachmentReferences, persistence, screen, scope, defaultDispatcher)
    }
    private val bootstrapMcpSnapshot = MutableStateFlow<BootstrapMcpSnapshot?>(null)
    private val pendingSessionMcp = MutableStateFlow<Map<String, List<AiStudioScreenState.McpServer>>>(emptyMap())
    private val editor = MutableStateFlow(Draft())
    private val stream = MutableStateFlow(LiveText())
    private var renderOwner: AuroraTurn? = null
    private var subagentHistoryJob: Job? = null
    private var subagentHistoryChatId: String? = null
    private val renderer = ReplyRenderStream(
        schedule = { milliseconds, action -> scope.launch { delay(milliseconds); enqueue { action() } } },
        publish = { stream.value = it },
    )
    private val fixture = mutableMapOf<String, List<Message>>()
    private val turns = mutableMapOf<String, AuroraTurn>()
    // Optimistic rows shown before the domain confirms them. They live outside the workspace
    // because a rejected attempt must stay visible without becoming chat history.
    private val uncommittedMessages = MutableStateFlow<Map<String, List<User>>>(emptyMap())
    private val expandedReplies = mutableMapOf<Pair<String, String>, Pair<Reply, Reply>>()
    private lateinit var workspace: AuroraWorkspace
    private val selected get() = chat(workspace.selectedId)
    private val workspaceFiles = WorkspaceFiles()
    private val htmlWidgetTheme = MutableStateFlow<HtmlWidgetTheme?>(null)
    private val stagedHtmlMarkup = mutableMapOf<String, StagedHtmlMarkup>()
    private val htmlPreviewJobs = mutableMapOf<String, Job>()
    private val agentSettingsRefresh = MutableStateFlow(0L)
    private val markdownViewer = markdownInteractor?.let { interactor ->
        MarkdownViewerStoreImpl(interactor, defaultDispatcher,
            onClose = { sessionId, levelId ->
                screen.update {
                    val opened = (it.attachmentViewer as? AttachmentViewerState.Markdown)?.document
                    if (opened?.sessionId == sessionId && opened.levels.first().id == levelId) {
                        it.copy(attachmentViewer = null)
                    } else it
                }
            },
            onOpenExternally = ::requestExternalFileOpen,
            onCopyCreated = { sessionId ->
                enqueue {
                    if (screen.value.chat?.id == sessionId) workspaceFiles.refreshCatalog(screen, persistence)
                }
            },
        )
    }

    override val screenState = screen.asStateFlow()
    override val draft = editor.asStateFlow()
    override val liveText = stream.asStateFlow()

    private fun reportStorageError() {
        screen.update { it.copy(storageError = SaveError) }
    }

    init {
        if (markdownViewer != null) scope.launch {
            markdownViewer.state.collect { markdown ->
                screen.update { state ->
                    val opened = (state.attachmentViewer as? AttachmentViewerState.Markdown)?.document
                    if (opened != null && markdown != null && opened.levels.first().id == markdown.levels.first().id) {
                        state.copy(attachmentViewer = AttachmentViewerState.Markdown(markdown))
                    } else state
                }
            }
        }
        if (turnInteractor != null) scope.launch {
            val selectedChat = screen.map { state ->
                state.chat?.takeIf { it.configuration != null && state.sessionBootstrap == null }?.id
            }.distinctUntilChanged()
            combine(selectedChat, agentSettingsRefresh, ::Pair).collectLatest { (chatId, _) ->
                screen.update { state -> state.copy(agentSettings = null, agentSettingError = null) }
                if (chatId == null) return@collectLatest
                withContext(defaultDispatcher) {
                    turnInteractor.observeAgentSettings(chatId) { settings ->
                        screen.update { state ->
                            if (state.chat?.id == chatId && state.sessionBootstrap == null) {
                                state.copy(agentSettings = settings?.toScreen(chatId, draft = false))
                            } else state
                        }
                    }
                }
            }
        }
        if (sessionBootstrap != null) scope.launch {
            screen.map { it.sessionBootstrap?.let { draft -> draft.id to draft.picker.confirmed?.engine?.id } }
                .distinctUntilChanged().collectLatest { selection ->
                    bootstrapMcpSnapshot.value = null
                    screen.update { it.copy(bootstrapMcpServers = emptyList()) }
                    val (draftId, engineId) = selection ?: return@collectLatest
                    if (engineId == null) return@collectLatest
                    sessionBootstrap.configuredMcpChanges.collectLatest configuredMcp@{
                        val servers = withContext(defaultDispatcher) {
                            sessionBootstrap.configuredMcpServers(engineId)
                        }.getOrElse { failure ->
                            println("heartbeat.aistudio: не удалось загрузить MCP-серверы движка: ${failure.message ?: failure}")
                            return@configuredMcp
                        }.map { it.toScreen() }
                        bootstrapMcpSnapshot.value = BootstrapMcpSnapshot(draftId, engineId, servers)
                        screen.update { state ->
                            if (state.sessionBootstrap?.id == draftId && state.sessionBootstrap.picker.confirmed?.engine?.id == engineId) {
                                state.copy(bootstrapMcpServers = servers)
                            } else state
                        }
                    }
                }
        }
        if (sessionBootstrap != null) scope.launch {
            combine(screen.map { it.chat?.id }.distinctUntilChanged(), sessionBootstrap.mcpServers, ::Pair)
                .collect { (id, servers) ->
                    pendingSessionMcp.update { it - servers.keys }
                    screen.update {
                        if (it.chat?.id == id) it.copy(mcpServers = sessionMcpServers(id)) else it
                    }
                }
        }
        if (persistence != null) scope.launch {
            screen.map { it.chat?.takeIf { chat -> chat.configuration != null }?.id }
                .distinctUntilChanged().collectLatest { id ->
                    if (id != null) coroutineScope {
                        launch { observeContextUsage(id, persistence) }
                        persistence.observeSecurityMode(id).retryWhen { failure, _ ->
                            if (failure !is StudioRepositoryException) return@retryWhen false
                            reportStorageError()
                            delay(1_000)
                            true
                        }.collect { securityMode ->
                            enqueue {
                                if (screen.value.chat?.id == id) {
                                    updateChat(id) { it.copy(summary = it.summary.copy(securityMode = securityMode)) }
                                    screen.update { it.copy(chat = it.chat?.copy(securityMode = securityMode)) }
                                }
                            }
                        }
                    }
                }
        }
        if (catalogChanges != null) {
            val previousChange = catalogChanges.replayCache.lastOrNull()
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                catalogChanges.filterIsInstance<ProjectsSessionsChange.SessionAdded>().collect { change ->
                    if (change != previousChange) enqueue {
                        addStoredSession(change.session, change.project, payloadLoaded = false)
                        screen.update(::withProjectsSessions)
                    }
                }
            }
        }
        scope.launch {
            previousClose?.join()
            workspace = restore()
            val restored = workspace
            launch {
                snapshots.write(
                    restored,
                    onSaved = {
                        screen.update { if (it.storageError == WorkspaceSaveError) it.copy(storageError = null) else it }
                    },
                    onFailure = {
                        screen.update { if (it.storageError == null) it.copy(storageError = WorkspaceSaveError) else it }
                        saveRetryRequests.trySend(Unit)
                    },
                )
            }
            restoreInitialSession()
            restoreBackgroundQueue()
            launch {
                projectsSessionsStore?.state?.collect { state ->
                    enqueue {
                        if (state.storageError && screen.value.storageError != RestoreError) reportStorageError()
                        screen.update(::withProjectsSessions)
                    }
                }
            }
            for (command in commands) {
                try {
                    val before = screen.value.sessionBootstrap
                    command()
                    val after = screen.value.sessionBootstrap
                    if (after != null && (after.text != before?.text || after.attachments != before.attachments)) {
                        updateProjectDraftStorage { saveProjectDraft(after) }
                    }
                } catch (_: StudioRepositoryException) {
                    reportStorageError()
                }
            }
        }
        scope.launch {
            while (saveRequests.receiveCatching().isSuccess) {
                delay(SaveInterval)
                enqueue(::save)
            }
        }
        scope.launch {
            while (saveRetryRequests.receiveCatching().isSuccess) {
                delay(SaveRetryInterval)
                // Read the latest state on the command loop; a failed transition may have rolled back.
                enqueue(::save)
            }
        }
    }

    private suspend fun observeContextUsage(id: String, storage: StudioWorkspaceStorage) {
        storage.observeContextUsage(id).retryWhen { failure, _ ->
            if (failure !is StudioRepositoryException) return@retryWhen false
            reportStorageError()
            delay(1_000)
            true
        }.collect { usage ->
            enqueue {
                val chat = screen.value.chat
                if (chat?.id == id && (chat.contextUsage != usage || chat.contextPercent != usage?.percent)) {
                    updateChat(id) { it.copy(summary = it.summary.withUsage(usage)) }
                    screen.update { it.copy(chat = chat.withUsage(usage)) }
                }
            }
        }
    }

    override fun dispatch(action: AiStudioAction) {
        val state = screen.value
        val editedChat = when (action) {
            is AiStudioAction.EditDraft -> action.chatId
            is AiStudioAction.SelectDraftText -> action.chatId
            is AiStudioAction.MessageReference.EditText -> action.chatId
            is AiStudioAction.MessageReference.EditContent -> action.chatId
            is AiStudioAction.MessageReference.DeleteQuote -> action.chatId
            else -> null
        }
        if (remoteTurns != null && editedChat != null && editedChat in state.submittingDrafts) return
        if ((state.subagentConversation != null || state.chat?.mockSubagent == true) && state.sessionBootstrap == null) {
            when (action) {
                is AiStudioAction.EditDraft, is AiStudioAction.SelectDraftText, AiStudioAction.Send, is AiStudioAction.SendChatDraft,
                is AiStudioAction.MessageReference.EditText, is AiStudioAction.MessageReference.EditContent,
                is AiStudioAction.MessageReference.DeleteQuote -> return
                else -> Unit
            }
        }
        when (action) {
            is AiStudioAction.EditDraft -> {
                if (state.sessionBootstrap?.id == action.chatId) {
                    enqueue {
                        val bootstrap = screen.value.sessionBootstrap?.takeIf { it.id == action.chatId } ?: return@enqueue
                        screen.update { it.copy(sessionBootstrap = bootstrap.copy(text = action.text)) }
                    }
                    return
                }
                // Keep text feedback immediate. Only a small editor snapshot is touched on this path.
                editReferenceDraft(action.chatId) {
                    if (it.references == null) it.copy(text = action.text)
                    else if (!it.references.hasQuotes) {
                        it.withBody(it.body().copy(content = listOf(ChatMessageBody.Node.Text(action.text))))
                    } else it
                }
            }
            is AiStudioAction.SelectDraftText -> editReferenceDraft(action.chatId) {
                it.copy(
                    selectionStart = action.start.coerceIn(0, it.selectionLength()),
                    selectionEnd = action.end.coerceIn(0, it.selectionLength()),
                )
            }
            is AiStudioAction.MessageReference.EditText -> editReferenceDraft(action.chatId) {
                it.withBody(it.body().editText(action.index, action.value))
            }
            is AiStudioAction.MessageReference.DeleteQuote -> editReferenceDraft(action.chatId) {
                it.withBody(it.body().removeQuote(action.index))
            }
            is AiStudioAction.MessageReference.EditContent -> editReferenceDraft(action.chatId) {
                it.withEditedContent(action.parts)
            }
            AiStudioAction.Send -> screen.value.chat?.id?.let(::submitChatDraft)
            is AiStudioAction.SearchPromptReferences -> promptReferenceSearch?.request(action)
            is AiStudioAction.UpdateHtmlWidgetTheme ->
                htmlWidgetTheme.value = HtmlWidgetTheme(action.tokens.toMap(), action.widthCssPx)
            is AiStudioAction.SendChatDraft -> submitChatDraft(action.chatId)
            is AiStudioAction.UpdateDraftAttachment -> {
                // An edit accepted before Send keeps its position in the command queue.
                if (action.draftId !in state.submittingDrafts) enqueue { updateDraftAttachment(action) }
            }
            AiStudioAction.CancelTurn -> screen.value.chat?.id?.let(::requestTurnCancellation)
            is AiStudioAction.CancelChatTurn -> requestTurnCancellation(action.chatId)
            is AiStudioAction.AnswerPermission -> (action.chatId ?: screen.value.chat?.id)?.let { id ->
                enqueue { answerPermission(id, action) }
            }
            is AiStudioAction.MarkdownViewer -> scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val opened = (screen.value.attachmentViewer as? AttachmentViewerState.Markdown)?.document
                if (opened?.current?.id?.let { it == action.action.levelId } == true) {
                    markdownViewer?.dispatch(action.action)
                }
            }
            else -> enqueue { handle(action) }
        }
    }

    private fun enqueue(command: suspend () -> Unit) {
        commands.trySend(command)
    }

    @Suppress("CyclomaticComplexMethod")
    private suspend fun handle(action: AiStudioAction) {
        when (action) {
            is AiStudioAction.FlushDraft -> {
                rememberDraft(editor.value)
                val saved = snapshots.saveNow(workspace).isSuccess
                if (!saved) screen.value.chat?.id?.let(::reportChatSaveError)
                action.completion.complete(saved)
            }
            is AiStudioAction.EditDraft, is AiStudioAction.SelectDraftText, AiStudioAction.Send, is AiStudioAction.SendChatDraft,
            is AiStudioAction.UpdateDraftAttachment,
            is AiStudioAction.SearchPromptReferences, is AiStudioAction.UpdateHtmlWidgetTheme,
            AiStudioAction.CancelTurn, is AiStudioAction.CancelChatTurn, is AiStudioAction.AnswerPermission,
            -> Unit
            is AiStudioAction.MessageReference -> handleMessageReference(action)
            is AiStudioAction.ReadAt -> readAt(action)
            is AiStudioAction.LoadOlderMessages -> if (screen.value.chat?.id == action.chatId &&
                selected.olderBefore == action.before
            ) loadOlderMessages()
            is AiStudioAction.OpenChat -> openChat(action.id)
            is AiStudioAction.ArchiveChat -> updateProjectsSessions(SessionAction.Archive(action.id))
            is AiStudioAction.RenameSession -> updateProjectsSessions(SessionAction.Rename(action.id, action.title))
            is AiStudioAction.DeleteSession -> updateProjectsSessions(SessionAction.Delete(action.id))
            AiStudioAction.NewChat -> newChat()
            is AiStudioAction.SearchChats, AiStudioAction.ExpandChatSearch, AiStudioAction.CollapseChatSearch,
            AiStudioAction.ExpandChats, AiStudioAction.CollapseChats,
            -> Unit
            AiStudioAction.CreateSessionWithoutProject -> showSessionBootstrap(SessionBootstrapState.Project.Ungrouped)
            AiStudioAction.CreateSession -> {
                val project = screen.value.chat?.projectId?.let { SessionBootstrapState.Project.Existing(it) }
                showSessionBootstrap(project ?: SessionBootstrapState.Project.Ungrouped, screen.value.chat?.project)
            }
            is AiStudioAction.CreateSessionInProject -> showSessionBootstrapForProject(action.id)
            AiStudioAction.LoadBootstrapProjects -> loadBootstrapProjects(screen, catalog, defaultDispatcher)
            AiStudioAction.DismissSessionBootstrap -> {
                val state = screen.value
                state.sessionBootstrap?.let { draft ->
                    state.pendingAttachments[draft.id].orEmpty().forEach(::discardAttachmentCopy)
                }
                enginePicker?.close()
                screen.update(::withoutSessionBootstrap)
            }
            is AiStudioAction.EnginePicker -> handleEnginePicker(action)
            is AiStudioAction.BootstrapProject -> {
                val project = screen.value.sessionBootstrap?.project
                updateBootstrapProject(screen, sessionBootstrap, defaultDispatcher, action)
                val bootstrap = screen.value.sessionBootstrap
                if (bootstrap != null && bootstrap.project != project) {
                    val saved = loadProjectDraft(bootstrap.project)
                    val target = bootstrap.copy(id = nextId(), text = saved.text, attachments = saved.attachments)
                    publishBootstrap(target)
                    enginePicker?.start(target) { picker ->
                        screen.update { state ->
                            val current = state.sessionBootstrap
                            if (current?.id == target.id && current.project == target.project) {
                                state.copy(sessionBootstrap = current.copy(picker = picker))
                            } else state
                        }
                    }
                }
            }
            is AiStudioAction.SubmitSessionBootstrap -> {
                val draftId = screen.value.sessionBootstrap?.id ?: return
                if (!hasPendingAttachmentWork(draftId) && !screen.value.isChangingAgentSetting(draftId)) {
                    submitSessionBootstrap(screen, enginePicker, action, ::openBootstrappedSession)
                }
            }
            is AiStudioAction.RenameProject -> updateProjectsSessions(ProjectAction.Rename(action.id, action.title))
            is AiStudioAction.DeleteProject -> updateProjectsSessions(ProjectAction.Delete(action.id))
            is AiStudioAction.NewProjectChat -> newChat(action.project)
            is AiStudioAction.SetScenario -> updateSummary { it.copy(scenario = action.scenario) }
            is AiStudioAction.SelectSecurityMode -> selectSecurityMode(action)
            is AiStudioAction.SetAgentSetting -> setAgentSetting(action)
            AiStudioAction.RefreshAgentSettings -> agentSettingsRefresh.update { it + 1 }
            is AiStudioAction.OpenEngineAcpSettings -> Unit
            is AiStudioAction.SetAccess -> updateSummary { it.copy(access = action.access) }
            is AiStudioAction.SetEffort -> updateSummary { it.copy(effort = action.effort) }
            is AiStudioAction.Attach -> if (importAttachment == null) attach(action.fileId) else Unit
            is AiStudioAction.ImportAttachment -> importAttachments(action.draftId, AiStudioAction.ImportAttachments.Origin.File) { importFiles ->
                importFiles(listOf(action.reference))
            }
            is AiStudioAction.ImportAttachments -> importAttachments(action.draftId, action.origin, action.source)
            is AiStudioAction.AttachmentPickerFailed -> reportAttachmentError(action.draftId)
            is AiStudioAction.ConfirmAttachment -> confirmAttachment(action)
            is AiStudioAction.CancelAttachment ->
                consumePendingAttachment(action.draftId, action.fileId)?.let(::discardAttachmentCopy)
            is AiStudioAction.SaveHtmlMarkup -> saveHtmlMarkup(action)
            is AiStudioAction.SaveViewedImageCopy -> saveViewedImageCopy(action)
            is AiStudioAction.SaveViewedDiagram -> saveViewedDiagram(action)
            is AiStudioAction.RetryEditedImageCopy -> {
                findEditedCopyDraft(action.sessionId, action.id)?.let { file ->
                    val original = loadEditedCopyDraft(file) ?: return
                    persistEditedImageCopy(action.sessionId, original, openOnSuccess = false)
                }
            }
            is AiStudioAction.DownloadEditedImageCopy -> {
                if (screen.value.artifactToSave == null) {
                    val file = findEditedCopyDraft(action.sessionId, action.id)?.let { loadEditedCopyDraft(it) } ?: return
                    screen.update { it.copy(artifactToSave = file) }
                }
            }
            is AiStudioAction.Detach -> detach(action.fileId)
            is AiStudioAction.Retry -> retry(action.id, action.expectedFailedRevisionId)
            is AiStudioAction.EditMessage -> editMessage(action.id)
            is AiStudioAction.JumpToEditedMessage -> jumpToEditedMessage(action.chatId, action.messageId)
            AiStudioAction.ConfirmEditSwitch -> screen.value.pendingEditMessageId?.let { editMessage(it, discardCurrent = true) }
            AiStudioAction.DismissEditSwitch -> screen.update { it.copy(pendingEditMessageId = null) }
            AiStudioAction.DiscardConflictedEdit -> discardConflictedEdit()
            AiStudioAction.CancelMessageEdit -> cancelMessageEdit()
            is AiStudioAction.InteractWithRequest, is AiStudioAction.Choose,
            is AiStudioAction.EditAnswer, is AiStudioAction.MoveQuestion,
            is AiStudioAction.SkipQuestion, is AiStudioAction.SubmitAnswers -> {
                val id = workspace.selectedId
                val remote = remoteTurns
                if (remote != null && (remote.isRunning(id) || remote.request(id) != null)) {
                    remote.answerQuestionnaire(id, action)
                    screen.update { if (it.chat?.id == id) it.copy(request = remote.request(id)) else it }
                } else turns[id]?.answer(action)
            }
            is AiStudioAction.ToggleFiles -> {
                workspaceFiles.toggleFiles(screen, action.visible, persistence)
                if (action.visible) screen.value.chat?.id?.let { restoreEditedCopyDrafts(it) }
            }
            is AiStudioAction.ShowFileSearch -> screen.update { workspaceFiles.setSearchVisible(it, action.visible) }
            is AiStudioAction.SearchFiles -> screen.update { workspaceFiles.search(it, action.text) }
            is AiStudioAction.AttachCatalogFile -> attachCatalogFile(action)
            is AiStudioAction.LoadHtmlPreview -> loadHtmlPreview(action)
            is AiStudioAction.ReleaseHtmlPreview -> releaseHtmlPreview(action.key)
            is AiStudioAction.OpenFile -> openViewer(workspaceFiles.find(action.id))
            is AiStudioAction.OpenAttachmentLink -> openAttachmentLink(action.target)
            is AiStudioAction.ExternalFileOpenFinished -> screen.update {
                it.copy(
                    fileToOpenExternally = null,
                    storageError = if (action.failed) ExternalFileOpenError
                    else it.storageError.takeUnless { error -> error == ExternalFileOpenError },
                )
            }
            is AiStudioAction.RemoveUnavailableFile -> persistence?.let {
                workspaceFiles.removeUnavailable(screen, it, action.sessionId, action.id)
            }
            is AiStudioAction.OpenResult -> openViewer(findMessage(action.id).let { (it as? Reply)?.result })
            is AiStudioAction.OpenArtifact ->
                findArtifact(action.replyId, action.fileId)?.let { openViewer(it, action.htmlPreviewSize) }
            is AiStudioAction.CopyFile -> if (screen.value.fileToCopy == null) {
                val opened = loadAttachment(workspaceFiles.find(action.id)) ?: return
                screen.update { it.copy(fileToCopy = opened) }
            }
            is AiStudioAction.FileCopyFinished -> screen.update {
                it.copy(
                    fileToCopy = null,
                    storageError = if (action.failed) "Не удалось скопировать вложение" else it.storageError,
                )
            }
            is AiStudioAction.SaveFile -> saveAttachment(workspaceFiles.find(action.id))
            is AiStudioAction.SaveArtifact -> saveAttachment(findArtifact(action.replyId, action.fileId))
            is AiStudioAction.ArtifactSaveFinished -> screen.update {
                it.copy(
                    artifactToSave = null,
                    storageError = if (action.failed) "Не удалось сохранить вложение" else it.storageError,
                )
            }
            is AiStudioAction.MarkdownViewer -> Unit
            AiStudioAction.CloseViewer -> closeViewer()
            is AiStudioAction.ToggleWork -> screen.update { it.copy(expandedWork = it.expandedWork.toggle(action.id)) }
            is AiStudioAction.ToggleStep -> screen.update {
                it.copy(expandedSteps = it.expandedSteps.toggle("${action.replyId}/${action.stepId}"))
            }
            is AiStudioAction.ToggleWorkEvent -> if (screen.value.chat != null) {
                screen.toggleStoredEvent(selected, action, persistence, expandedReplies)
            }
            is AiStudioAction.OpenProtocolSubagent -> screen.update {
                if (it.sessionBootstrap != null || action.sessionId !in it.protocolSubagents) it
                else it.copy(openProtocolSubagentId = action.sessionId, referenceJump = null)
            }
            is AiStudioAction.OpenSubagentWork -> openSubagentWork(action.target)
            AiStudioAction.CloseSubagentConversation -> screen.update {
                it.copy(referenceJump = null, openProtocolSubagentId = null)
            }
            is AiStudioAction.SetWorkExpanded -> if (screen.value.chat != null) {
                screen.setWorkExpanded(selected, action, persistence, expandedReplies)
            }
        }
    }

    private fun requestTurnCancellation(id: String) {
        val remote = remoteTurns
        if (remote?.requestCancellation(id) != true) {
            enqueue {
                if (remote?.request(id) != null) remote.cancelBackground(id)
                else turns[id]?.stop()
            }
            return
        }
        screen.update {
            if (it.chat?.id == id && remote.isStopping(id)) it.copy(activity = Activity.Stopping, request = null) else it
        }
    }

    private suspend fun answerPermission(id: String, action: AiStudioAction.AnswerPermission) {
        val remote = remoteTurns
        if (remote != null && (remote.isRunning(id) || remote.request(id) != null)) {
            remote.answer(id, action.requestId, action.allow)
        } else turns[id]?.answer(action)
    }

    private suspend fun restoreInitialSession() {
        val active = workspace.activeChats()
        val last = active.firstOrNull { it.id == workspace.selectedId } ?: active.firstOrNull()
        if (last != null) openChat(last.id, acknowledgeResult = false)
        if (screen.value.chat == null) {
            showSessionBootstrap(SessionBootstrapState.Project.Ungrouped)
        }
    }

    private suspend fun restoreBackgroundQueue() {
        val storage = persistence ?: return
        if (remoteTurns == null) return
        val ids = screen.readStored { storage.sessionsWithPendingPrompts() } ?: return
        for (id in ids) {
            if (id == workspace.selectedId) continue
            val entry = workspace.chats.firstOrNull { it.summary.id == id } ?: continue
            val loaded = screen.readStored { storage.load(entry) } ?: continue
            updateChat(id) { loaded }
            resumeQueuedSend(loaded)
        }
    }

    private suspend fun openChat(id: String, acknowledgeResult: Boolean = true) {
        if (enginePicker?.isApplyingToChat == true) return
        val currentDraft = editor.value
        if (currentDraft.chatId != null && currentDraft.chatId != id) {
            rememberDraft(currentDraft)
            if (snapshots.saveNow(workspace).isFailure) {
                reportChatSaveError(currentDraft.chatId)
                return
            }
        }
        val entry = workspace.chats.firstOrNull { it.summary.id == id } ?: return
        val localTurn = id in turns || remoteTurns?.isRunning(id) == true
        val loaded = if (entry.payloadLoaded && localTurn) entry
        else screen.readStored { persistence?.load(entry) ?: entry } ?: return
        enginePicker?.close()
        val target = if (acknowledgeResult) loaded.withReadResult() else loaded
        if (target !== entry) updateChat(id) { target }
        projectsSessionsStore?.dispatch(SessionAction.Select(id))?.getOrThrow()
        projectsSessionsStore?.dispatch(PanelAction.CollapsePanel)?.getOrThrow()
        workspace = workspace.copy(selectedId = id)
        observeBackground(id)
        if (screen.value.chat?.id == id && target.messages === entry.messages) {
            screen.update { withProjectsSessions(withoutSessionBootstrap(it).copy(chat = target.summary, referenceJump = null, openProtocolSubagentId = null)) }
            if (target !== loaded) save()
        } else {
            showChat(target)
        }
        observeSubagentHistory(id)
        resumeQueuedSend(target)
    }

    private suspend fun loadOlderMessages() {
        val chat = selected
        val loaded = screen.readStored { persistence?.loadOlder(chat) } ?: return
        updateChat(chat.summary.id) { loaded }
        val messages = history(loaded)
        workspaceFiles.refresh(messages)
        screen.update {
            it.copy(
                messages = withUncommitted(chat.summary.id, messages), olderMessagesBefore = loaded.olderBefore,
                fileGroups = workspaceFiles.groups(it.fileSearch),
            )
        }
        workspaceFiles.refreshCatalog(screen, persistence)
    }

    private suspend fun showChat(target: AuroraChat, fromBootstrap: Boolean = false) {
        val id = target.summary.id
        val savedEdit = target.messageEditDraft
        val source = if (savedEdit != null && persistence != null) {
            screen.readStored { persistence.referenceSource(id, savedEdit.targetMessageId) }
        } else null
        val conflict = savedEdit != null && persistence != null &&
            (source?.revisionId != savedEdit.baseRevisionId || (source.message as? ChatHistoryEntry.User)?.delivery != ChatHistoryEntry.Delivery.Failed)
        if (target.messageEditConflict != conflict) updateChat(id) { it.copy(messageEditConflict = conflict) }
        val edit = savedEdit.takeUnless { conflict }
        val before = editor.getAndUpdate {
            if (edit == null) Draft(
                id, target.draft, target.messageBody?.displayReferences(),
                selectionStart = target.draftSelectionStart.coerceIn(0, target.messageBody?.selectionLength() ?: target.draft.length),
                selectionEnd = target.draftSelectionEnd.coerceIn(0, target.messageBody?.selectionLength() ?: target.draft.length),
            ) else Draft(
                id, edit.text, edit.body?.displayReferences(), edit.targetMessageId, true,
                edit.selectionStart.coerceIn(0, edit.body?.selectionLength() ?: edit.text.length),
                edit.selectionEnd.coerceIn(0, edit.body?.selectionLength() ?: edit.text.length),
            )
        }
        rememberDraft(before)
        val messages = history(target)
        val visibleMessages = withUncommitted(id, messages)
        val turn = turns[id]
        requestRender(turn)
        val live = remoteTurns?.reply(id) ?: turn?.reply
        if (turn == null && live != null) renderer.update(id, live.id, live.text)
        val anchorIndex = visibleMessages.indexOfFirst { it.id == target.anchor.messageId }
        val restoredIndex = when {
            live?.id == target.anchor.messageId && live != null -> 0
            anchorIndex < 0 -> 0
            else -> anchorIndex + if (live == null) 0 else 1
        }
        val differentChat = screen.value.chat?.id != id
        if (differentChat) {
            stagedHtmlMarkup.values.mapNotNull(StagedHtmlMarkup::png).forEach(::discardAttachmentCopy)
            stagedHtmlMarkup.clear()
            workspaceFiles.selectSession()
            htmlPreviewJobs.values.forEach { it.cancel() }
            htmlPreviewJobs.clear()
        }
        workspaceFiles.refresh(messages)
        screen.update {
            val next = withoutSessionBootstrap(it).copy(
                loading = false,
                chat = target.summary,
                mcpServers = sessionMcpServers(id),
                messages = visibleMessages,
                olderMessagesBefore = target.olderBefore,
                live = live,
                referenceJump = null,
                referenceUnavailable = false,
                pendingEditMessageId = null,
                conflictedEditText = if (conflict) savedEdit.body?.originalReferenceText() ?: savedEdit.text else null,
                request = remoteTurns?.request(id) ?: turn?.request,
                activity = remoteTurns?.activity(id) ?: turn?.activity ?: Activity.Idle,
                restoreAnchor = target.anchor,
                restoreIndex = restoredIndex,
                openedHistory = AiStudioScreenState.OpenedHistory(live?.id ?: visibleMessages.firstOrNull()?.id),
                fileGroups = workspaceFiles.groups(it.fileSearch),
                attachmentLoadFailures = if (differentChat) emptySet() else it.attachmentLoadFailures,
                htmlPreviews = if (differentChat) mapOf() else it.htmlPreviews,
                removedAttachmentLinks = if (differentChat) emptySet() else it.removedAttachmentLinks,
                attachments = target.copy(messageEditConflict = conflict).activeAttachments(),
                attachmentViewer = null,
                subagents = workspace.subagents(id),
                protocolSubagents = if (differentChat) emptyMap() else it.protocolSubagents,
                openProtocolSubagentId = null,
                composerFocusAfterBootstrap = id.takeIf { fromBootstrap },
            )
            withProjectsSessions(next)
        }
        workspaceFiles.refreshCatalog(screen, persistence)
        restoreEditedCopyDrafts(id)
        save()
    }


    private suspend fun newChat(project: String? = null) {
        val current = screen.value.chat
        if (catalog != null) {
            val id = project?.let { raw -> workspace.chats.firstOrNull { it.summary.project == raw }?.summary?.projectId ?: raw }
                ?: projectsSessionsStore?.state?.value?.selectedSessionId?.let {
                    catalog.findSession(SessionId.parse(it))?.projectId?.value?.toString()
                } ?: ProjectId.Ungrouped.value.toString()
            showSessionBootstrapForProject(id)
            return
        }
        val chat = Chat(nextId(), Chat.UntitledTitle, project ?: current?.project ?: Chat.UngroupedProjectKey)
        workspace = workspace.insert(AuroraChat(chat))
        openChat(chat.id)
    }


    private fun addStoredSession(session: Session, project: Project, payloadLoaded: Boolean = true): String {
        val id = session.id.value.toString()
        if (workspace.chats.none { it.summary.id == id }) {
            val chat = Chat(
                id, ChatPrompt.displayTitle(session.title), project.title,
                navigationStatus = session.workState.toNavigationStatus(),
                projectId = project.id.value.toString(),
            )
            workspace = workspace.insert(AuroraChat(chat, payloadLoaded = payloadLoaded))
        }
        return id
    }

    private suspend fun showSessionBootstrap(project: SessionBootstrapState.Project, title: String? = null) {
        if (enginePicker?.isApplyingToChat == true) return
        projectsSessionsStore?.dispatch(PanelAction.CollapsePanel)?.getOrThrow()
        val saved = loadProjectDraft(project)
        val bootstrap = SessionBootstrapState(
            project, projectTitle = title, id = nextId(), attachments = saved.attachments, text = saved.text,
            picker = ChatEnginePickerState(loading = enginePicker != null),
        )
        publishBootstrap(bootstrap)
        enginePicker?.start(bootstrap) { publishBootstrap(bootstrap.copy(picker = it)) }
    }

    private suspend fun loadProjectDraft(project: SessionBootstrapState.Project): ProjectComposerDraft =
        updateProjectDraftStorage {
            val saved = preferences.observeString(projectDraftKey(project)).first()
            val draft = if (saved.isEmpty()) ProjectComposerDraft() else Json.decodeFromString<ProjectComposerDraft>(saved)
            draft.copy(attachments = draft.attachments.map {
                it.copy(catalogSnapshotId = draft.catalogSnapshotIds[it.id])
            })
        } ?: ProjectComposerDraft()

    private suspend fun <T> updateProjectDraftStorage(operation: suspend () -> T): T? = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        reportStorageError()
        null
    }

    private suspend fun saveProjectDraft(bootstrap: SessionBootstrapState) {
        preferences.putString(
            projectDraftKey(bootstrap.project),
            Json.encodeToString(ProjectComposerDraft(
                bootstrap.text, bootstrap.attachments,
                bootstrap.attachments.mapNotNull { file -> file.catalogSnapshotId?.let { file.id to it } }.toMap(),
            )),
        )
    }

    private fun projectDraftKey(project: SessionBootstrapState.Project): String =
        "project-composer:" + ((project as? SessionBootstrapState.Project.Existing)?.id ?: ProjectId.Ungrouped.value)

    private fun publishBootstrap(bootstrap: SessionBootstrapState) {
        subagentHistoryJob?.cancel()
        screen.update { current ->
            val existing = current.sessionBootstrap
            val next = if (existing?.id == bootstrap.id) current else withoutSessionBootstrap(current)
            val updatedBootstrap = if (existing?.id == bootstrap.id) {
                existing.copy(picker = bootstrap.picker)
            } else bootstrap
            withProjectsSessions(next.copy(
                loading = false, sessionBootstrap = updatedBootstrap, filesVisible = false, attachmentViewer = null, referenceJump = null,
                openProtocolSubagentId = null, composerFocusAfterBootstrap = null,
            ))
        }
    }

    private fun configurationLabels(selection: Selection): Selection {
        val previous = workspace.chats.asSequence().mapNotNull { it.summary.configuration }
            .filter { it.engine.id == selection.engine.id }
        val model = selection.model?.let { choice ->
            if (choice.name != choice.id) choice
            else previous.firstNotNullOfOrNull { it.model?.takeIf { model -> model.id == choice.id && model.name != model.id } }
                ?: if (choice.id.startsWith("[") && choice.id.endsWith("]")) choice.copy(name = "Модель") else choice
        }
        val level = selection.level?.let { choice ->
            if (choice.name != choice.id) choice
            else previous.firstNotNullOfOrNull { it.level?.takeIf { level -> level.id == choice.id && level.name != level.id } } ?: choice
        }
        return selection.copy(model = model, level = level)
    }

    private suspend fun showSessionBootstrapForProject(id: String) {
        val row = screen.value.navigation.firstOrNull { it.project == id && it.expanded != null }
        val project = if (id == ProjectId.Ungrouped.value.toString()) SessionBootstrapState.Project.Ungrouped
        else SessionBootstrapState.Project.Existing(id)
        showSessionBootstrap(project, row?.title)
    }

    private fun sessionMcpServers(id: String?): List<AiStudioScreenState.McpServer> =
        sessionBootstrap?.mcpServers?.value?.get(id)?.map { it.toScreen() }
            ?: pendingSessionMcp.value[id].orEmpty()

    private suspend fun openBootstrappedSession(
        action: AiStudioAction.SubmitSessionBootstrap,
        result: SessionBootstrapResult.Created,
        configuration: Selection,
        files: List<File>,
    ) {
        val id = addStoredSession(result.session, result.project)
        val draftId = screen.value.sessionBootstrap?.id
        val snapshot = bootstrapMcpSnapshot.value
        if (snapshot != null && snapshot.draftId == draftId && snapshot.engineId == configuration.engine.id &&
            sessionBootstrap?.mcpServers?.value?.containsKey(id) != true
        ) {
            pendingSessionMcp.update { it + (id to snapshot.servers) }
        }
        val projectId = result.project.id.value.toString()
        updateChat(id) { chat ->
            chat.editDraft(action.prompt, files).copy(
                payloadLoaded = true,
                summary = chat.summary.copy(
                    configuration = configuration,
                    scenario = action.scenario,
                    access = action.access,
                    effort = action.effort ?: chat.summary.effort,
                ),
            )
        }
        workspace = workspace.copy(selectedId = id)
        val remote = remoteTurns
        val pending = if (remote == null) null else {
            pendingMessage(chat(id).summary, action.prompt.trim(), files, references = null)
        }
        if (pending != null) {
            uncommittedMessages.update { it + (id to listOf(pending)) }
            screen.update { it.copy(submittingDrafts = it.submittingDrafts + id) }
        }
        // Show the created chat and its prompt before attachment copies and the navigation round-trip.
        showChat(chat(id), fromBootstrap = pending != null)
        observeBackground(id)
        observeSubagentHistory(id)
        try {
            projectsSessionsStore?.dispatch(SessionAction.Select(id))?.getOrThrow()
            projectsSessionsStore?.dispatch(PanelAction.CollapsePanel)?.getOrThrow()
            val placed = files.map { file -> placeAttachmentInSession(file, projectId, id) }
            val moved = files.zip(placed).filter { (before, after) -> before.managedCopyPath != after.managedCopyPath }
            val prompt = if (moved.isEmpty() || attachmentReferences == null) action.prompt else {
                withContext(defaultDispatcher) { attachmentReferences.rebindLinks(action.prompt, moved) }
            }
            updateChat(id) { chat -> chat.editDraft(prompt, placed).copy(payloadLoaded = true) }
            val placedPending = pending?.copy(text = prompt.trim(), files = placed)
            if (placedPending != null) updateUncommitted(id, placedPending)
            editor.update { if (it.chatId == id) it.copy(text = prompt) else it }
            screen.update { state -> if (state.chat?.id == id) state.copy(attachments = placed) else state }
            if (snapshots.saveNow(workspace).isSuccess) {
                updateProjectDraftStorage {
                    preferences.remove(projectDraftKey(action.project))
                    moved.forEach { (before, _) -> discardAttachmentCopy(before) }
                }
            }
            if (remote != null && placedPending != null) send(editor.value, placedPending.id, fromBootstrap = true)
        } catch (cancelled: CancellationException) {
            pending?.let { rejectUncommitted(id, it.id, "Отправка отменена") }
            throw cancelled
        } catch (failure: StudioRepositoryException) {
            pending?.let { rejectUncommitted(id, it.id, SaveError) }
            throw failure
        } catch (failure: Exception) {
            pending?.let { rejectUncommitted(id, it.id, sendFailureReason(failure)) }
            println("heartbeat.aistudio: не удалось открыть созданную сессию: ${failure.message ?: failure}")
        }
        save()
    }

    private suspend fun placeAttachmentInSession(file: File, projectId: String, sessionId: String): File {
        if (file.catalogSnapshotId != null) return file
        val useCase = importAttachment ?: return file
        val location = file.attachmentLocation() as? AttachmentLocation.ManagedCopy ?: return file
        val target = AttachmentCopyTarget(projectId, sessionId, isDraft = false, generatedImage = location.originalUri == null)
        val placed = withContext(defaultDispatcher) { useCase.copyToSession(location, target) }.getOrNull() ?: return file
        return file.copy(managedCopyPath = placed.relativePath)
    }

    private fun readAt(action: AiStudioAction.ReadAt) {
        if (workspace.selectedId != action.chatId) return
        val chat = selected
        val seen = if (action.anchor == Anchor()) chat.withReadResult() else chat
        if (chat.anchor == action.anchor && seen === chat) return
        updateChat(action.chatId) { seen.copy(anchor = action.anchor) }
        if (seen === chat) {
            saveRequests.trySend(Unit)
        } else {
            screen.update { withProjectsSessions(it.copy(chat = seen.summary)) }
            save()
        }
    }

    private suspend fun updateProjectsSessions(action: ProjectsSessionsAction) {
        val previous = workspace
        projectsSessionsStore?.dispatch(action)?.getOrThrow()
        updateWorkspaceAfterNavigation(action)
        screen.update { current ->
            when (action) {
                is ProjectAction.Rename, is SessionAction.Rename -> {
                    val chat = workspace.chats.firstOrNull { it.summary.id == current.chat?.id }
                    withProjectsSessions(current.copy(chat = chat?.summary))
                }
                else -> withProjectsSessions(current)
            }
        }
        if (workspace !== previous) save()
    }

    private fun updateWorkspaceAfterNavigation(action: ProjectsSessionsAction) {
        if (action is SessionAction.Archive) {
            workspace = workspace.copy(archivedChats = workspace.archivedChats + action.id)
            screen.update { it.copy(pendingAttachments = it.pendingAttachments - action.id) }
        }
        val navigation = projectsSessionsStore?.state?.value ?: return
        when (action) {
            is ProjectAction.Delete -> {
                if (navigation.deletionError == null) {
                    removeDeletedChats { it.summary.projectId == action.id }
                }
            }
            is SessionAction.Delete -> {
                if (navigation.deletionError == null) {
                    removeDeletedChats { it.summary.id == action.id }
                }
            }
            is ProjectAction.Rename -> {
                if (navigation.renameError == null) {
                    workspace = workspace.renameProject(action.id, action.title)
                }
            }
            is SessionAction.Rename -> {
                if (navigation.renameError == null) {
                    updateChat(action.id) { it.copy(summary = it.summary.copy(title = action.title)) }
                }
            }
            else -> Unit
        }
    }

    private fun withProjectsSessions(screen: AiStudioScreenState): AiStudioScreenState =
        workspace.withProjectsSessions(screen, projectsSessionsStore?.state?.value ?: ProjectsSessionsState())

    private fun removeDeletedChats(matches: (AuroraChat) -> Boolean) {
        val removed = workspace.deletedChatIds(matches)
        if (removed.isEmpty()) return
        val clearedChat = screen.value.chat?.id in removed
        if (clearedChat) {
            subagentHistoryJob?.cancel()
            editor.value = Draft()
        }
        for (id in removed) {
            remoteTurns?.discard(id)
            turns.remove(id)?.stop()
        }
        workspace = workspace.withoutChats(removed)
        pendingSessionMcp.update { it - removed.toSet() }
        screen.update { it.copy(pendingAttachments = it.pendingAttachments - removed) }
        if (clearedChat) {
            requestRender(null)
            screen.update { current ->
                withProjectsSessions(AiStudioScreenState(
                    loading = false,
                    storageError = current.storageError,
                    fileChoices = current.fileChoices,
                    allowsFileImport = current.allowsFileImport,
                ))
            }
        }
    }

    private val failedSecurityModeSelections = mutableMapOf<String, String?>()

    private fun selectSecurityMode(action: AiStudioAction.SelectSecurityMode) {
        val id = action.chatId
        val current = screen.value
        val settings = current.agentSettingsFor(id)
        if (current.isChangingAgentSetting(id)) return
        if (action.target != null && settings?.target != action.target) return
        val mode = settings?.settings?.firstOrNull { it.placement == AgentSettings.Placement.Mode }
        if (action.key != null && (mode?.key != action.key || mode.owner != AgentSettings.Owner.InChat)) return
        if (screen.value.sessionBootstrap?.id == id) {
            enginePicker?.chooseSecurityMode(action)
            return
        }
        val interactor = turnInteractor ?: return
        if (id != screen.value.chat?.id || id in screen.value.applyingSecurityModeFor || remoteTurns?.isRunning(id) == true) return
        val value = action.value ?: failedSecurityModeSelections[id]
        screen.update { it.copy(applyingSecurityModeFor = it.applyingSecurityModeFor + id, securityModeErrors = it.securityModeErrors - id) }
        scope.launch {
            val result = withContext(defaultDispatcher) {
                val sessionId = action.target?.engineSessionId
                val selected = interactor.selectSecurityMode(id, value, sessionId, action.key)
                if (action.value == null && value != null && selected.isSuccess) {
                    interactor.selectSecurityMode(id, null, sessionId, action.key)
                } else selected
            }
            enqueue {
                val failure = result.exceptionOrNull()
                if (failure == null) failedSecurityModeSelections.remove(id) else failedSecurityModeSelections[id] = value
                screen.update {
                    val errors = if (failure == null) it.securityModeErrors - id else it.securityModeErrors +
                        (id to (failure.message ?: "Не удалось применить режим"))
                    it.copy(applyingSecurityModeFor = it.applyingSecurityModeFor - id, securityModeErrors = errors)
                }
            }
        }
    }

    private fun setAgentSetting(action: AiStudioAction.SetAgentSetting) {
        val current = screen.value
        val id = action.target.chatId
        val snapshot = current.agentSettingsFor(id)?.takeIf { it.target == action.target } ?: return
        if (current.isChangingAgentSetting(id) || id in current.applyingSecurityModeFor ||
            current.sessionBootstrap?.picker?.let { it.securityModeBusy || it.step != null } == true ||
            current.chatEnginePicker?.loading == true ||
            remoteTurns?.isRunning(id) == true
        ) return
        val setting = snapshot.settings.firstOrNull {
            it.key == action.key && it.placement == AgentSettings.Placement.Menu && it.owner == AgentSettings.Owner.InChat
        } ?: return
        if (!setting.accepts(action.value)) return
        val request = AgentSettings.Pending(action.target, action.key, action.value)
        screen.update { it.copy(agentSettingOperations = it.agentSettingOperations + (request.target to request), agentSettingError = null) }
        scope.launch {
            var failure: kotlin.Throwable? = null
            try {
                val result = if (action.target.draft) enginePicker?.setAgentSetting(action)
                else withContext(defaultDispatcher) {
                    turnInteractor?.setAgentSetting(id, action.target.engineSessionId, action.key, action.value)
                }
                failure = result?.exceptionOrNull()
            } finally {
                enqueue {
                    screen.update { state ->
                        if (state.agentSettingOperations[request.target] !== request) return@update state
                        val error = failure?.takeIf { state.agentSettingsFor(id)?.target == action.target }?.let {
                            AgentSettings.EditError(action.target, action.key, setting.name, it.message ?: "Не удалось изменить настройку")
                        }
                        state.copy(
                            agentSettingOperations = state.agentSettingOperations - request.target,
                            agentSettingError = error ?: state.agentSettingError,
                        )
                    }
                }
            }
        }
    }

    private fun updateSummary(transform: (Chat) -> Chat) {
        updateChat(workspace.selectedId) { it.copy(summary = transform(it.summary)) }
        screen.update { withProjectsSessions(it.copy(chat = selected.summary)) }
        save()
    }

    private fun handleEnginePicker(action: AiStudioAction.EnginePicker) {
        val picker = enginePicker ?: return
        val current = screen.value
        if ((current.sessionBootstrap?.id ?: current.chat?.id)?.let(current::isChangingAgentSetting) == true) return
        if (current.sessionBootstrap != null || current.chatEnginePicker != null) {
            picker.handle(action)
        } else if (action is AiStudioAction.EnginePicker.Open) {
            val chat = current.chat ?: return
            val configuration = chat.configuration ?: return
            if (remoteTurns?.isRunning(chat.id) != true) picker.startExisting(chat.id, configuration, action.step)
        }
    }

    private fun configurationApplied(id: String, configuration: Selection) {
        if (workspace.chats.none { it.summary.id == id }) return
        updateChat(id) { it.copy(summary = it.summary.copy(configuration = configuration)) }
        screen.update { current ->
            if (current.chat?.id == id) current.copy(chat = chat(id).summary) else current
        }
        save()
    }

    @Throwable(CancellationException::class)
    private suspend fun attach(id: String) {
        val file = AuroraMock.inputs.firstOrNull { it.id == id } ?: return
        if (screen.value.attachments.none { it.id == id }) attachments(screen.value.attachments + file)
    }

    private fun importAttachments(id: String, origin: AiStudioAction.ImportAttachments.Origin, source: AttachmentImportSource) {
        val useCase = importAttachment ?: return
        if (!hasAttachmentDraft(id) || hasPendingAttachmentWork(id)) return
        val copyTarget = draftCopyTarget(
            id, generatedImage = origin == AiStudioAction.ImportAttachments.Origin.ClipboardImage,
        )
        screen.update {
            it.copy(
                importingAttachmentsFor = it.importingAttachmentsFor + id,
                attachmentErrorFor = it.attachmentErrorFor.takeUnless { failedId -> failedId == id },
                attachmentErrorMessage = it.attachmentErrorMessage.takeUnless { _ -> it.attachmentErrorFor == id },
            )
        }
        scope.launch {
            try {
                source.withReferences { references ->
                    for (reference in references) {
                        val result = withContext(defaultDispatcher) { useCase(reference, copyTarget) }
                        enqueue {
                            result.fold(
                                onSuccess = { enqueueAttachmentConfirmation(id, it.display()) },
                                onFailure = { reportAttachmentError(id) },
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                enqueue { reportAttachmentError(id) }
            } finally {
                enqueue { screen.update { it.copy(importingAttachmentsFor = it.importingAttachmentsFor - id) } }
            }
        }
    }

    private fun draftCopyTarget(draftId: String, generatedImage: Boolean): AttachmentCopyTarget {
        val bootstrap = screen.value.sessionBootstrap?.takeIf { it.id == draftId }
        val projectId = if (bootstrap != null) {
            (bootstrap.project as? SessionBootstrapState.Project.Existing)?.id
        } else chat(draftId).summary.projectId
        return AttachmentCopyTarget(
            projectId = projectId ?: ProjectId.Ungrouped.value.toString(),
            scopeId = draftId, isDraft = bootstrap != null, generatedImage = generatedImage,
        )
    }

    private fun hasPendingAttachmentWork(draftId: String): Boolean =
        draftId in screen.value.importingAttachmentsFor || screen.value.pendingAttachments[draftId].orEmpty().isNotEmpty()

    private fun withoutSessionBootstrap(state: AiStudioScreenState): AiStudioScreenState {
        val draftId = state.sessionBootstrap?.id ?: return state
        return state.copy(sessionBootstrap = null, pendingAttachments = state.pendingAttachments - draftId)
    }

    private fun enqueueAttachmentConfirmation(draftId: String, file: File) {
        if (!hasAttachmentDraft(draftId)) {
            discardAttachmentCopy(file)
            return
        }
        screen.update { state ->
            val queue = state.pendingAttachments[draftId].orEmpty() + file
            state.copy(pendingAttachments = state.pendingAttachments + (draftId to queue))
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun confirmAttachment(action: AiStudioAction.ConfirmAttachment) {
        if (!hasAttachmentDraft(action.draftId)) return
        val file = screen.value.pendingAttachments[action.draftId]?.firstOrNull() ?: return
        if (file.id != action.fileId) return
        val details = file.withAttachmentDetails(action.name, action.description, action.deferredReading) ?: return
        val updated = applyDraftImageEdit(action.draftId, details, action.editedImage, action.editedThumbnail) ?: return
        addAttachment(action.draftId, updated)
        consumePendingAttachment(action.draftId, action.fileId)
    }

    @Throwable(CancellationException::class)
    private suspend fun updateDraftAttachment(action: AiStudioAction.UpdateDraftAttachment) {
        val state = screen.value
        val bootstrap = state.sessionBootstrap
        val draftId = bootstrap?.id ?: state.chat?.id
        if (draftId != action.draftId || bootstrap?.operation != null) return
        if (!hasAttachmentDraft(action.draftId)) return
        val files = bootstrap?.attachments ?: state.attachments
        val file = files.firstOrNull { it.id == action.fileId } ?: return
        if (file.catalogSnapshotId != null && selected.messageEditDraft == null) return
        val details = file.withAttachmentDetails(action.name, action.description, action.deferredReading) ?: return
        val updated = applyDraftImageEdit(action.draftId, details, action.editedImage, action.editedThumbnail) ?: return
        val updatedFiles = files.map { if (it.id == file.id) updated else it }
        if (bootstrap == null) {
            attachments(updatedFiles)
        } else {
            screen.update {
                it.copy(sessionBootstrap = it.sessionBootstrap?.copy(attachments = updatedFiles))
                    .clearAttachmentError(action.draftId)
            }
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun applyDraftImageEdit(
        draftId: String,
        details: File,
        editedImage: AttachmentImportSource?,
        thumbnail: String?,
    ): File? = when {
        editedImage == null -> details
        details.image == null -> null
        else -> importEditedImage(draftId, details, editedImage, pngCopyName(details.name), thumbnail)
    }

    @Throwable(CancellationException::class)
    private suspend fun importEditedImage(
        scopeId: String,
        file: File,
        source: AttachmentImportSource,
        copyName: String? = null,
        editedThumbnail: String? = null,
        onFailure: () -> Unit = { reportAttachmentError(scopeId, "Не удалось сохранить копию изображения") },
    ): File? {
        val useCase = importAttachment ?: return null
        val target = draftCopyTarget(scopeId, generatedImage = true)
        var copy: File? = null
        try {
            source.withReferences { references ->
                val imported = withContext(defaultDispatcher) { useCase(references.single(), target).getOrThrow() }.display()
                val stem = file.name.substringBeforeLast('.').ifBlank { file.name }
                copy = imported.copy(
                    kind = "${EditedImageKindPrefix}Копия",
                    name = copyName ?: "${stem.removeSuffix("-edited")}-edited.png",
                    description = file.description,
                    image = imported.image?.let { it.copy(thumbnail = editedThumbnail ?: it.thumbnail) },
                    deferredReading = file.deferredReading || imported.exceedsInlineImageLimit,
                )
            }
            return checkNotNull(copy)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            copy?.let(::discardAttachmentCopy)
            onFailure()
            return null
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun saveViewedDiagram(action: AiStudioAction.SaveViewedDiagram) {
        if (!action.completion.isActive) return
        val state = screen.value
        val opened = state.attachmentViewer
        val nested = (opened as? AttachmentViewerState.Markdown)?.document?.current
        val file = opened?.previewFile?.takeIf {
            state.chat?.id == action.sessionId && it.openId == action.fileId &&
                it.diagramKind != null
        }
        if (file == null) {
            action.completion.complete("Исходник недоступен")
            return
        }
        val message = try {
            when (action) {
                is AiStudioAction.SaveViewedDiagram.Source -> saveOpenedDiagramSource(file, nested?.id, action)
                is AiStudioAction.SaveViewedDiagram.Copy -> saveOpenedDiagramCopy(action)
            }
        } catch (cancelled: CancellationException) {
            action.completion.cancel(cancelled)
            throw cancelled
        }
        action.completion.complete(message)
    }

    @Throwable(CancellationException::class)
    private suspend fun saveOpenedDiagramSource(
        file: File,
        levelId: String?,
        action: AiStudioAction.SaveViewedDiagram.Source,
    ): String? {
        val save = saveDiagramSource ?: return "Запись в исходник недоступна"
        val result = withContext(defaultDispatcher) {
            val location = file.attachmentLocation().takeIf { file.canWriteDiagramSource }
            save(location, DiagramSourceRevision(action.expectedText), DiagramSourceRevision(action.text))
        }
        val saved = result.getOrElse { failure ->
            return when (failure) {
                is DiagramSourceSaveException.Conflict -> "Исходник изменился вне редактора. Правки остались в редакторе."
                is DiagramSourceSaveException.Unavailable -> "Исходник недоступен для записи"
                else -> "Не удалось записать исходник"
            }
        }
        if (levelId != null) {
            markdownViewer?.dispatch(MarkdownViewerAction.DiagramSourceSaved(levelId, saved.text))
        } else {
            screen.update { state ->
                val preview = state.attachmentViewer as? AttachmentViewerState.Preview
                if (preview?.file !== file) state
                else state.copy(attachmentViewer = preview.copy(file = file.copy(content = saved.text, base64Encoded = false)))
            }
        }
        return null
    }

    @Throwable(CancellationException::class)
    private suspend fun saveOpenedDiagramCopy(action: AiStudioAction.SaveViewedDiagram.Copy): String? {
        val save = saveDiagramCopy ?: return "Сохранение копии недоступно"
        val result = withContext(defaultDispatcher) {
            val content = when (val input = action.content) {
                is AiStudioAction.SaveViewedDiagram.Copy.Content.PlantUml ->
                    EditedCopyContent.PlantUml(input.text.encodeToByteArray())
                is AiStudioAction.SaveViewedDiagram.Copy.Content.Mermaid ->
                    EditedCopyContent.Mermaid(input.text.encodeToByteArray())
                is AiStudioAction.SaveViewedDiagram.Copy.Content.Png -> EditedCopyContent.Png(input.bytes)
            }
            save(action.sessionId, action.name, action.description, content)
        }
        if (result.isFailure) return "Не удалось сохранить вложение. Повторите попытку."
        if (screen.value.chat?.id == action.sessionId) workspaceFiles.refreshCatalog(screen, persistence)
        return null
    }

    @Throwable(CancellationException::class)
    private suspend fun saveHtmlMarkup(action: AiStudioAction.SaveHtmlMarkup) {
        val state = screen.value
        val source = (state.attachmentViewer as? AttachmentViewerState.Preview)?.file
        if (!action.completion.isActive || state.chat?.id != action.sessionId || source?.openId != action.fileId ||
            !source.isHtml || source.htmlVersionEvicted || !hasAttachmentDraft(action.sessionId) ||
            (source.storedAttachmentId == null && source.attachmentLocation() == null) ||
            (action.png == null && action.markers.isEmpty())
        ) {
            action.completion.complete(false)
            return
        }
        var imported: File? = null
        try {
            val png = action.png?.let { image ->
                val importer = checkNotNull(importAttachment)
                val target = draftCopyTarget(action.sessionId, generatedImage = true)
                image.source.withReferences { references ->
                    imported = withContext(defaultDispatcher) {
                        importer(references.single(), target).getOrThrow()
                    }.display()
                }
                val file = checkNotNull(imported)
                val fileImage = checkNotNull(file.image)
                file.copy(
                    name = source.htmlMarkupPngName(),
                    image = fileImage.copy(thumbnail = image.thumbnail ?: fileImage.thumbnail),
                    kind = "${EditedImageKindPrefix}Разметка HTML",
                    deferredReading = file.exceedsInlineImageLimit,
                )
            }
            if (!action.completion.complete(true)) {
                imported?.let(::discardAttachmentCopy)
                return
            }
            val markup = StagedHtmlMarkup(source, action.markers, png)
            stagedHtmlMarkup.put(action.fileId, markup)?.png?.let(::discardAttachmentCopy)
        } catch (cancelled: CancellationException) {
            imported?.let(::discardAttachmentCopy)
            action.completion.cancel(cancelled)
            throw cancelled
        } catch (_: Exception) {
            imported?.let(::discardAttachmentCopy)
            action.completion.complete(false)
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun saveViewedImageCopy(action: AiStudioAction.SaveViewedImageCopy) {
        val loader = imageLoader ?: return
        val state = screen.value
        val preview = state.attachmentViewer as? AttachmentViewerState.Preview ?: return
        val original = preview.file.takeIf { state.chat?.id == action.sessionId && it.openId == action.fileId } ?: return
        if (original.image == null && original.diagramKind != AiStudioScreenState.ReplyDiagramKind.PlantUml) return
        val name = action.name?.let(::pngCopyName)
        val source = if (name != null) {
            original.withAttachmentDetails(name, action.description, deferredReading = false) ?: return
        } else original
        val copy = importEditedImage(action.sessionId, source, action.source, name, action.thumbnail) {
            reportViewerCopyError(preview)
        } ?: return
        val loaded = withContext(defaultDispatcher) { loader.load(copy).getOrNull() }
        if (loaded == null) {
            discardAttachmentCopy(copy)
            reportViewerCopyError(preview)
            return
        }
        if (saveEditedImageCopy == null) {
            screen.update { if (it.attachmentViewer === preview) it.copy(attachmentViewer = AttachmentViewerState.Preview(loaded)) else it }
        } else {
            persistEditedImageCopy(action.sessionId, loaded, openOnSuccess = true)
        }
    }

    private fun reportViewerCopyError(preview: AttachmentViewerState.Preview) {
        screen.update { if (it.attachmentViewer === preview) it.copy(attachmentViewer = preview.copy(copyError = true)) else it }
    }

    private fun findEditedCopyDraft(sessionId: String, id: String): File? =
        screen.value.editedImageCopyDrafts[sessionId]?.firstOrNull { it.file.id == id }?.file

    @Throwable(CancellationException::class)
    private suspend fun persistEditedImageCopy(sessionId: String, file: File, openOnSuccess: Boolean) {
        val saveCopy = saveEditedImageCopy ?: return
        val location = file.attachmentLocation() ?: return
        val attachment = AttachmentFile(file.id, file.name, location, file.description, file.mimeType, file.sourceSizeBytes)
        val (result, metadata) = withContext(defaultDispatcher) {
            val bytes = checkNotNull(file.imageBytes())
            saveCopy(sessionId, attachment, bytes, file.image?.thumbnail) to bytes.editedPngKind()
        }
        val prepared = file.copy(kind = metadata)
        val snapshot = result.getOrNull()
        val failure = result.exceptionOrNull() as? EditedImageCopySaveException
        screen.update { state ->
            val current = state.editedImageCopyDrafts[sessionId].orEmpty().filterNot { it.file.id == file.id }
            val drafts = if (snapshot == null) {
                current + AiStudioScreenState.EditedImageCopyDraft(prepared, databaseBusy = failure?.busy == true)
            } else current
            val updated = if (drafts.isEmpty()) state.editedImageCopyDrafts - sessionId
            else state.editedImageCopyDrafts + (sessionId to drafts)
            if (state.chat?.id != sessionId) return@update state.copy(editedImageCopyDrafts = updated)
            state.copy(
                editedImageCopyDrafts = updated,
                attachmentViewer = if (!openOnSuccess) state.attachmentViewer
                else snapshot?.let { AttachmentViewerState.Preview(prepared.copy(storedAttachmentId = it)) },
                filesVisible = snapshot == null || state.filesVisible,
            )
        }
        if (screen.value.chat?.id == sessionId) workspaceFiles.refreshCatalog(screen, persistence)
    }

    @Throwable(CancellationException::class)
    private suspend fun loadEditedCopyDraft(file: File): File? = withContext(defaultDispatcher) {
        if (file.content.isNotEmpty()) file else imageLoader?.load(file)?.getOrNull()
    }

    @Throwable(CancellationException::class)
    private suspend fun restoreEditedCopyDrafts(sessionId: String) {
        val saveCopy = saveEditedImageCopy ?: return
        val recovered = withContext(defaultDispatcher) { saveCopy.drafts(sessionId).getOrNull() } ?: return
        screen.update { state ->
            val current = state.editedImageCopyDrafts[sessionId].orEmpty()
                .filter { workspaceFiles.find(it.file.id) == null }
            val added = recovered.map { it.display() }.filter { copy ->
                workspaceFiles.find(copy.id) == null && current.none { it.file.id == copy.id }
            }.map { AiStudioScreenState.EditedImageCopyDraft(it, databaseBusy = false) }
            val drafts = current + added
            val updated = if (drafts.isEmpty()) state.editedImageCopyDrafts - sessionId
            else state.editedImageCopyDrafts + (sessionId to drafts)
            state.copy(editedImageCopyDrafts = updated)
        }
    }

    private fun pngCopyName(name: String): String = name.trim().let {
        if (it.endsWith(".png", ignoreCase = true)) it.dropLast(4) + ".png" else "$it.png"
    }

    private fun File.withAttachmentDetails(name: String, description: String?, deferredReading: Boolean): File? {
        val label = name.trim()
        if (label.isEmpty() || label.any(Char::isISOControl) || deferredReading && !canDeferReading) return null
        return copy(name = label, description = description?.trim()?.takeIf(String::isNotEmpty), deferredReading = deferredReading)
    }

    private fun consumePendingAttachment(draftId: String, fileId: String): File? {
        val file = screen.value.pendingAttachments[draftId]?.firstOrNull()?.takeIf { it.id == fileId } ?: return null
        screen.update { state ->
            val queue = state.pendingAttachments[draftId].orEmpty()
            if (queue.firstOrNull()?.id != fileId) return@update state
            val remaining = queue.drop(1)
            val pending = if (remaining.isEmpty()) state.pendingAttachments - draftId
            else state.pendingAttachments + (draftId to remaining)
            state.copy(pendingAttachments = pending)
        }
        return file
    }

    private fun discardAttachmentCopy(file: File) {
        if (file.catalogSnapshotId != null) return
        val useCase = importAttachment ?: return
        val location = file.attachmentLocation() as? AttachmentLocation.ManagedCopy ?: return
        scope.launch {
            withContext(defaultDispatcher) { useCase.discard(location) }
        }
    }

    private suspend fun attachCatalogFile(action: AiStudioAction.AttachCatalogFile) {
        val storage = persistence ?: return
        val state = screen.value
        val bootstrap = state.sessionBootstrap
        val project = bootstrap?.takeIf { it.id == action.draftId }?.project as? SessionBootstrapState.Project.Existing
        val session = state.chat?.takeIf { bootstrap == null && it.id == action.draftId }
        val files = screen.readStored {
            when {
                project != null -> storage.listProjectFiles(project.id)
                session != null -> storage.listFiles(session.id)
                else -> emptyList()
            }
        } ?: return
        val file = files.firstOrNull { it.storedAttachmentId == action.id } ?: run {
            reportAttachmentError(action.draftId, "Вложение недоступно в каталоге")
            return
        }
        val current = screen.value
        if (current.sessionBootstrap?.project != bootstrap?.project || !hasAttachmentDraft(action.draftId)) return
        val draftFiles = current.sessionBootstrap?.attachments ?: current.attachments
        if (draftFiles.any { it.catalogSnapshotId == action.id }) return
        // Different versions of the same original need distinct composer keys.
        addAttachment(action.draftId, file.copy(id = action.id, catalogSnapshotId = action.id))
    }

    @Throwable(CancellationException::class)
    private suspend fun addAttachment(draftId: String, file: File) {
        if (screen.value.sessionBootstrap?.id == draftId) {
            screen.update { state ->
                val bootstrap = state.sessionBootstrap ?: return@update state
                state.copy(sessionBootstrap = bootstrap.copy(attachments = bootstrap.attachments + file))
            }
            return
        }
        if (!hasAttachmentDraft(draftId)) return
        updateChat(draftId) { chat -> chat.withActiveAttachments(chat.activeAttachments() + file) }
        val files = chat(draftId).activeAttachments()
        screen.update { if (it.chat?.id == draftId) it.copy(attachments = files) else it }
        saveAttachmentsNow(draftId)
    }

    private fun hasAttachmentDraft(id: String): Boolean =
        screen.value.sessionBootstrap?.id == id ||
            workspace.chats.any { it.summary.id == id && it.payloadLoaded && id !in workspace.archivedChats }

    private fun reportAttachmentError(id: String, message: String? = null) {
        if (hasAttachmentDraft(id)) screen.update { it.copy(attachmentErrorFor = id, attachmentErrorMessage = message) }
    }

    private fun AiStudioScreenState.clearAttachmentError(id: String) =
        if (attachmentErrorFor == id) copy(attachmentErrorFor = null, attachmentErrorMessage = null) else this

    @Throwable(CancellationException::class)
    private suspend fun detach(fileId: String) {
        val bootstrap = screen.value.sessionBootstrap
        if (bootstrap == null) {
            val chat = screen.value.chat ?: return
            attachments(screen.value.attachments.filterNot { it.id == fileId })
        } else {
            screen.update {
                it.copy(sessionBootstrap = it.sessionBootstrap?.let { current ->
                    current.copy(attachments = current.attachments.filterNot { file -> file.id == fileId })
                    }).clearAttachmentError(bootstrap.id)
            }
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun attachments(value: List<File>) {
        val chatId = workspace.selectedId
        if (editor.value.body().htmlMarkup.isNotEmpty()) {
            val attachedIds = value.mapTo(mutableSetOf(), File::id)
            editReferenceDraft(chatId) { draft ->
                val body = draft.body()
                val kept = body.htmlMarkup.filter { it.fileId in attachedIds }.map { markup ->
                    markup.copy(pngFileId = markup.pngFileId?.takeIf { it in attachedIds })
                }
                draft.withBody(body.copy(htmlMarkup = kept))
            }
        }
        updateChat(chatId) { it.withActiveAttachments(value) }
        screen.update { it.copy(attachments = value).clearAttachmentError(workspace.selectedId) }
        saveAttachmentsNow(workspace.selectedId)
    }

    @Throwable(CancellationException::class)
    private suspend fun saveAttachmentsNow(chatId: String) {
        rememberDraft(editor.value)
        if (snapshots.saveNow(workspace).isFailure) reportChatSaveError(chatId)
    }

    private fun AuroraChat.activeAttachments(): List<File> =
        messageEditDraft?.takeUnless { messageEditConflict }?.let { edit ->
            edit.attachments.map { it.display().copy(catalogSnapshotId = it.storageId, description = edit.attachmentDescriptions[it.id]) }
        } ?: attachments

    private fun AuroraChat.withActiveAttachments(value: List<File>): AuroraChat {
        val edit = messageEditDraft?.takeUnless { messageEditConflict } ?: return editDraft(files = value)
        return copy(messageEditDraft = edit.copy(
            attachments = value.map { it.forTurn().copy(storageId = it.catalogSnapshotId ?: it.storedAttachmentId) },
            attachmentDescriptions = value.associate { it.id to it.description },
            revision = nextId(), updatedAt = Clock.System.now().toEpochMilliseconds(),
        ))
    }

    private fun editReferenceDraft(chatId: String, edit: (Draft) -> Draft) {
        editor.update { if (it.chatId == chatId) edit(it) else it }
        saveRequests.trySend(Unit)
    }

    private suspend fun handleMessageReference(action: AiStudioAction.MessageReference) {
        val chatId = action.chatId
        if (screen.value.chat?.id != chatId) return
        when (action) {
            is AiStudioAction.MessageReference.EditText, is AiStudioAction.MessageReference.DeleteQuote,
            is AiStudioAction.MessageReference.EditContent -> Unit
            is AiStudioAction.MessageReference.DeleteReply ->
                editReferenceDraft(chatId) { it.withBody(it.body().copy(reply = null)) }
            is AiStudioAction.MessageReference.Reply -> {
                val snapshot = readReferenceSnapshots(chatId, listOf(action.source))?.singleOrNull() ?: return
                editReferenceDraft(chatId) { it.withBody(it.body().copy(reply = snapshot)) }
            }
            is AiStudioAction.MessageReference.Quote -> {
                val quotes = readReferenceSnapshots(chatId, action.sources)?.map { ChatMessageBody.Node.Quote(it) } ?: return
                editReferenceDraft(chatId) { it.withBody(it.body().insertQuotes(action.textIndex, action.offset, quotes)) }
            }
            is AiStudioAction.MessageReference.Jump -> jumpToReference(chatId, action.reference)
            is AiStudioAction.MessageReference.DismissUnavailable -> screen.update { it.copy(referenceUnavailable = false) }
        }
    }

    private suspend fun readReferenceSnapshots(
        chatId: String,
        selections: List<AuroraReferenceSelection>,
    ): List<ChatSourceSnapshot>? {
        val storage = persistence
        val merged = selections.mergeReferenceSelections()
        val selectors = merged.map { it.messageId to it.revisionId }.distinct()
        val messages = mutableMapOf<Pair<String, Long?>, ChatHistoryEntry?>()
        for ((id, revision) in selectors) {
            messages[id to revision] = if (storage == null) findMessage(id)?.asReferenceEntry()
            else screen.readStored { storage.referenceSource(chatId, id, revision) }
        }
        val agent = selected.summary.configuration?.engine?.name
        val snapshots = withContext(defaultDispatcher) {
            merged.mapNotNull { selection -> messages[selection.messageId to selection.revisionId]?.snapshot(selection, agent) }
        }
        if (snapshots.size == merged.size) {
            screen.update { it.copy(referenceUnavailable = false) }
            return snapshots
        }
        screen.update { it.copy(referenceUnavailable = true) }
        return null
    }

    private suspend fun jumpToReference(chatId: String, reference: AuroraMessageReference) {
        val storage = persistence
        val snapshot = reference.snapshot
        val origin = snapshot.source
        val entry = if (storage == null) {
            screen.value.messages.firstOrNull { it.id.hashCode().toLong() == origin.messageId }?.asReferenceEntry()
        } else {
            screen.readStored { storage.referenceSource(chatId, null, origin.revisionId) }
                ?.takeIf { it.messageId == origin.messageId }
        }
        val source = entry?.message?.id
        if (entry == null || source == null) {
            screen.update { it.copy(referenceUnavailable = true) }
            return
        }
        if (storage != null && screen.value.messages.none { it.id == source }) {
            val loaded = screen.readStored { storage.loadThrough(selected, source) } ?: return
            updateChat(chatId) { loaded }
            screen.update { it.copy(messages = withUncommitted(chatId, history(loaded)), olderMessagesBefore = loaded.olderBefore) }
        }
        val target = snapshot.target(source)
        if (storage != null) {
            val current = screen.value.messages.firstOrNull { it.id == source }
            val revision = when (current) {
                is User -> current.revisionId
                is Reply -> current.revisionId
                null -> null
            }
            if (revision != entry.revisionId && current != null) {
                val historical = entry.display()
                screen.update { state -> state.copy(messages = state.messages.map { if (it === current) historical else it }) }
            }
        }
        revealWorkTarget(target)
    }

    private suspend fun jumpToEditedMessage(chatId: String, messageId: String) {
        if (screen.value.chat?.id != chatId || editor.value.editingMessageId != messageId) return
        val edit = chat(chatId).messageEditDraft ?: return
        val storage = persistence
        if (storage != null) {
            val source = screen.readStored { storage.referenceSource(chatId, messageId) }
            if (source == null || source.revisionId != edit.baseRevisionId) {
                screen.update { it.copy(referenceUnavailable = true) }
                return
            }
            if (screen.value.messages.none { it.id == messageId }) {
                val loaded = screen.readStored { storage.loadThrough(chat(chatId), messageId) } ?: return
                if (screen.value.chat?.id != chatId || editor.value.editingMessageId != messageId) return
                updateChat(chatId) { loaded }
                screen.update {
                    it.copy(messages = withUncommitted(chatId, history(loaded)), olderMessagesBefore = loaded.olderBefore)
                }
            }
        }
        if (screen.value.messages.none { it.id == messageId }) {
            screen.update { it.copy(referenceUnavailable = true) }
            return
        }
        screen.update {
            it.copy(
                referenceUnavailable = false,
                referenceJump = AuroraReferenceJump(
                    (it.referenceJump?.sequence ?: 0) + 1,
                    AuroraReferenceSelection(messageId, AuroraReferenceSelection.Kind.Message),
                    opensSubagentChat = false, isEditingJump = true,
                ),
            )
        }
    }

    private suspend fun openSubagentWork(target: AuroraReferenceSelection) {
        val state = screen.value
        if (state.sessionBootstrap != null || state.chat == null) return
        if (state.visibleSubagents.none { it.work == target }) return
        screen.setWorkExpanded(
            selected, AiStudioAction.SetWorkExpanded(
                target.messageId, expanded = true, stepId = target.stepId, eventId = target.eventId,
            ),
            persistence, expandedReplies,
        )
        screen.update {
            it.copy(
                referenceJump = AuroraReferenceJump((it.referenceJump?.sequence ?: 0) + 1, target, opensSubagentChat = true),
                openProtocolSubagentId = null,
            )
        }
    }

    private fun observeSubagentHistory(chatId: String) {
        val reader = readSubagentHistory ?: return
        if (subagentHistoryChatId == chatId && subagentHistoryJob?.isActive == true) return
        subagentHistoryJob?.cancel()
        subagentHistoryChatId = chatId
        val observation = scope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext.job
            val history = withContext(defaultDispatcher) { reader(chatId) }
            history.map { result ->
                result.getOrNull()?.associate { child ->
                    child.sessionId to AiStudioScreenState.SubagentConversation(
                        child.title ?: "Субагент", child.description.orEmpty(), child.status?.let { AiStudioScreenState.StepStatus.valueOf(it.name) },
                        child.messages.map(ChatHistoryEntry.Message::display), loading = false,
                    )
                }
            }.distinctUntilChanged().flowOn(defaultDispatcher).collect { children ->
                if (children != null) enqueue {
                    if (subagentHistoryJob !== owner) return@enqueue
                    screen.update {
                        if (it.chat?.id == chatId && it.sessionBootstrap == null) it.copy(protocolSubagents = children)
                        else it
                    }
                    syncSubagentWorkState(chatId, children)
                }
            }
        }
        subagentHistoryJob = observation
        observation.start()
    }

    private suspend fun revealWorkTarget(target: AuroraReferenceSelection) {
        val source = target.messageId
        val storage = persistence
        if (target.stepId != null) {
            screen.update { it.copy(expandedWork = it.expandedWork + source, expandedSteps = it.expandedSteps + "$source/${target.stepId}") }
            if (target.eventId != null) {
                screen.setWorkExpanded(
                    selected, AiStudioAction.SetWorkExpanded(source, expanded = true, stepId = target.stepId, eventId = target.eventId),
                    storage, expandedReplies,
                )
            }
        }
        screen.update {
            it.copy(
                referenceUnavailable = false,
                referenceJump = AuroraReferenceJump((it.referenceJump?.sequence ?: 0) + 1, target),
            )
        }
    }

    private fun submitChatDraft(chatId: String) {
        val draft = editor.value
        val state = screen.value
        if (draft.chatId != chatId || chatId in state.submittingDrafts) return
        // Sending stays unavailable while the agent works; the message queue will lift this later.
        if (state.activity != Activity.Idle) return
        if (draft.replacesFailedMessage) {
            screen.update { it.copy(submittingDrafts = it.submittingDrafts + chatId) }
            enqueue { submitEditedDraft(chatId) }
            return
        }
        val pending = unconfirmedMessage(chatId, draft) ?: return
        showUncommitted(chatId, pending)
        enqueue { send(draft, pending.id) }
    }

    private fun unconfirmedMessage(chatId: String, draft: Draft): User? {
        val state = screen.value
        val chat = state.chat?.takeIf { it.id == chatId } ?: return null
        if (!draft.body().canSend(state.attachments.isNotEmpty(), hasActiveTurn = false)) return null
        val pending = pendingMessage(chat, draft.text.trim(), state.attachments, draft.references)
        val failed = uncommitted(chatId).firstOrNull { it.id == draft.editingMessageId && it.delivery == Delivery.Failed }
        return if (failed == null) pending else pending.copy(id = failed.id)
    }

    private suspend fun submitEditedDraft(chatId: String) {
        val draft = editor.value
        val remote = remoteTurns
        if (draft.chatId != chatId || !draft.replacesFailedMessage || remote == null || remote.isRunning(chatId)) {
            finishDraftSubmission(chatId)
            return
        }
        rememberDraft(draft)
        val edit = chat(chatId).messageEditDraft
        if (edit == null || edit.targetMessageId != draft.editingMessageId ||
            !draft.body().canSend(edit.attachments.isNotEmpty(), hasActiveTurn = false) || hasPendingAttachmentWork(chatId) ||
            screen.value.isPromptBlockedBySecurityMode(chat(chatId).summary) ||
            screen.value.attachments.any { it.hasInvalidImageExtension() }
        ) {
            finishDraftSubmission(chatId)
            return
        }
        if (snapshots.saveNow(workspace).isFailure) {
            reportChatSaveError(chatId)
            finishDraftSubmission(chatId)
            return
        }
        val submission = RemoteChatTurns.Submission.Edited(edit) {
            if (workspace.chats.any { it.summary.id == chatId }) {
                updateChat(chatId) { current ->
                    if (current.messageEditDraft?.revision == edit.revision) {
                        current.copy(messageEditDraft = null, persistedThroughDomain = true)
                    } else current
                }
                restoreNormalDraft(chatId)
                finishDraftSubmission(chatId)
                save()
            }
        }
        startEngineTurn(remote, chatId, submission)
    }

    private fun pendingMessage(chat: Chat, text: String, files: List<File>, references: AuroraDraftReferences?): User {
        val remote = remoteTurns != null && chat.scenario != AiStudioScreenState.Scenario.Subagents
        return User(
            id = kotlin.uuid.Uuid.random().toString(),
            time = if (remote) Clock.System.now().toString().substringAfter('T').take(5) else MockTime,
            text = text,
            files = files,
            delivery = Delivery.Sending,
            scenario = chat.scenario,
            access = chat.access,
            retryAllowed = true,
            references = references,
        )
    }

    private fun showUncommitted(chatId: String, pending: User) {
        uncommittedMessages.update { it + (chatId to (listOf(pending) + it[chatId].orEmpty().filterNot { message -> message.id == pending.id })) }
        screen.update { state ->
            if (state.chat?.id != chatId) return@update state
            state.copy(
                messages = withUncommitted(chatId, state.messages.filterNot { it.id == pending.id }),
                submittingDrafts = state.submittingDrafts + chatId,
                attachmentErrorFor = state.attachmentErrorFor.takeUnless { failedId -> failedId == chatId },
                attachmentErrorMessage = state.attachmentErrorMessage.takeUnless { state.attachmentErrorFor == chatId },
            )
        }
    }

    private suspend fun send(draft: Draft, messageId: String, fromBootstrap: Boolean = false) {
        val chatId = draft.chatId ?: return
        try {
            sendSubmission(draft, messageId, chatId, fromBootstrap)
        } catch (cancelled: CancellationException) {
            rejectUncommitted(chatId, messageId, "Отправка отменена")
            throw cancelled
        } catch (failure: StudioRepositoryException) {
            rejectUncommitted(chatId, messageId, SaveError)
            throw failure
        } catch (failure: Exception) {
            rejectUncommitted(chatId, messageId, sendFailureReason(failure))
            println("heartbeat.aistudio: не удалось отправить сообщение: ${failure.message ?: failure}")
        }
    }

    private suspend fun sendSubmission(draft: Draft, messageId: String, chatId: String, fromBootstrap: Boolean) {
        val chat = workspace.chats.firstOrNull { it.summary.id == chatId }
        if (chat == null || workspace.selectedId != chatId) {
            rejectUncommitted(chatId, messageId, "Чат закрыт до отправки")
            return
        }
        if (enginePicker?.isApplyingToChat == true) {
            rejectUncommitted(chatId, messageId, "Дождитесь применения настроек движка")
            return
        }
        val text = draft.text.trim()
        val activeTurn = chatId in turns || remoteTurns?.isRunning(chatId) == true || remoteTurns?.request(chatId) != null
        if (hasPendingAttachmentWork(chatId)) {
            rejectUncommitted(chatId, messageId, "Дождитесь загрузки вложений")
            return
        }
        if (chat.attachments.any { it.hasInvalidImageExtension() }) {
            rejectUncommitted(chatId, messageId, "Недопустимый формат изображения")
            return
        }
        if (screen.value.isPromptBlockedBySecurityMode(chat.summary)) {
            rejectUncommitted(chatId, messageId, "Выберите режим доступа для чата")
            return
        }
        if (!draft.body().canSend(chat.attachments.isNotEmpty(), activeTurn)) {
            val reason = if (activeTurn) "Дождитесь завершения ответа" else "Сообщение пустое"
            rejectUncommitted(chatId, messageId, reason)
            return
        }
        val remote = remoteTurns
        if (remote != null && chat.summary.scenario != AiStudioScreenState.Scenario.Subagents) {
            sendToEngine(remote, draft, messageId, text, chat, fromBootstrap)
            return
        }
        val titleSource = text.ifBlank { draft.references?.nodes.orEmpty()
            .filterIsInstance<AuroraDraftReferences.Part.Quote>().firstOrNull()?.reference?.preview.orEmpty() }
        val summary = summaryForPrompt(chat, titleSource)
        if (summary == null) {
            rejectUncommitted(chatId, messageId, SaveError)
            return
        }
        val pending = uncommitted(chatId).firstOrNull { it.id == messageId } ?: return
        editor.compareAndSet(draft, Draft(chatId))
        updateChat(chatId) { it.editDraft(text = "", files = emptyList(), body = null).copy(summary = summary) }
        val submitted = pending.copy(files = chat.attachments, scenario = summary.scenario, access = summary.access)
        newTurn(submitted).sendPrompt()
        dropUncommitted(chatId, messageId)
        finishDraftSubmission(chatId, focusComposer = fromBootstrap)
    }

    private suspend fun sendToEngine(
        remote: RemoteChatTurns,
        draft: Draft,
        messageId: String,
        text: String,
        chat: AuroraChat,
        fromBootstrap: Boolean,
    ) {
        val id = chat.summary.id
        if (editor.value != draft) {
            rejectUncommitted(id, messageId, "Черновик изменился до отправки")
            return
        }
        val pending = uncommitted(id).firstOrNull { it.id == messageId } ?: return
        val find = findPromptReferences
        val importer = importAttachment
        val referencedImages = if (find == null || importer == null) emptyList() else {
            withContext(defaultDispatcher) { find.importPromptImages(chat, text, importer, attachmentReferences) }
        }
        if (editor.value != draft) {
            rejectUncommitted(id, messageId, "Черновик изменился до отправки")
            return
        }
        rememberDraft(draft)
        if (referencedImages.isNotEmpty()) {
            updateChat(id) { it.editDraft(files = it.attachments + referencedImages) }
        }
        val sendingFiles = this.chat(id).attachments
        if (pending.files != sendingFiles) updateUncommitted(id, pending.copy(files = sendingFiles))
        if (this.chat(id).draftRevision == null) {
            updateChat(id) { it.copy(draftRevision = nextId()) }
        }
        val submitted = this.chat(id)
        if (snapshots.saveNow(workspace).isFailure) {
            reportChatSaveError(id)
            rejectUncommitted(id, messageId, SaveError)
            return
        }
        val submission = RemoteChatTurns.Submission.New(
            messageId, text, submitted.attachments, checkNotNull(submitted.draftRevision), draft.references?.body,
        ) { consumeSubmittedDraft(draft, submitted, fromBootstrap) }
        startEngineTurn(remote, id, submission)
    }

    private fun withUncommitted(chatId: String, messages: List<Message>): List<Message> {
        val pending = uncommitted(chatId).filter { candidate -> messages.none { it.id == candidate.id } }
        return if (pending.isEmpty()) messages else pending + messages
    }

    private fun uncommitted(chatId: String): List<User> = uncommittedMessages.value[chatId].orEmpty()

    private fun updateUncommitted(chatId: String, message: User) {
        if (uncommitted(chatId).none { it.id == message.id }) return
        uncommittedMessages.update { map ->
            map + (chatId to map[chatId].orEmpty().map { if (it.id == message.id) message else it })
        }
        screen.update { state ->
            if (state.chat?.id != chatId) return@update state
            state.copy(messages = withUncommitted(chatId, state.messages.filterNot { it.id == message.id }))
        }
    }

    private fun dropUncommitted(chatId: String, messageId: String) {
        uncommittedMessages.update { map ->
            val current = map[chatId].orEmpty()
            if (current.none { it.id == messageId }) map
            else map + (chatId to current.filterNot { it.id == messageId })
        }
    }

    private fun rejectUncommitted(chatId: String, messageId: String, reason: String) {
        if (uncommitted(chatId).none { it.id == messageId }) return
        dropUncommitted(chatId, messageId)
        screen.update { state ->
            if (state.chat?.id != chatId) state else state.copy(
                messages = state.messages.filterNot { it.id == messageId },
                attachmentErrorFor = chatId.takeUnless { reason == "Отправка отменена" },
                attachmentErrorMessage = reason.takeUnless { it == "Отправка отменена" },
            )
        }
        finishDraftSubmission(chatId)
        saveRequests.trySend(Unit)
    }

    private fun sendFailureReason(failure: kotlin.Throwable): String = when (failure) {
        is StudioRepositoryException -> SaveError
        is CancellationException -> "Отправка отменена"
        else -> failure.message?.takeIf { it.isNotBlank() } ?: "Не удалось отправить сообщение"
    }

    private fun startEngineTurn(
        remote: RemoteChatTurns,
        id: String,
        submission: RemoteChatTurns.Submission,
    ) {
        observeBackground(id)
        if (screen.value.chat?.id == id) observeSubagentHistory(id)
        if (remote.isRunning(id)) return
        remote.start(
            id, submission, htmlWidgetTheme.value,
            render = { update ->
                if (workspace.chats.any { it.summary.id == id }) renderRemoteTurn(id, update)
            },
            complete = { outcome ->
                if (submission is RemoteChatTurns.Submission.New) {
                    if (uncommitted(id).any { it.id == submission.messageId }) {
                        val reason = outcome?.exceptionOrNull()?.let(::sendFailureReason)
                            ?: "Не удалось подтвердить отправку"
                        rejectUncommitted(id, submission.messageId, reason)
                    }
                }
                if (submission is RemoteChatTurns.Submission.Edited &&
                    workspace.chats.firstOrNull { it.summary.id == id }?.messageEditDraft != null
                ) {
                    outcome?.exceptionOrNull()?.takeUnless { it is CancellationException }?.let { error ->
                        if (screen.value.chat?.id == id) screen.update {
                            it.copy(storageError = error.message ?: "Не удалось применить изменения")
                        }
                    }
                    enqueue {
                        try {
                            reconcileFailedEdit(submission.draft)
                        } finally {
                            finishDraftSubmission(id)
                        }
                    }
                }
                if (workspace.chats.any { it.summary.id == id }) {
                    when (val failure = outcome?.exceptionOrNull()) {
                        is StudioRepositoryException -> reportChatSaveError(id)
                        is AttachmentTransferException -> if (submission is RemoteChatTurns.Submission.Edited) {
                            reportAttachmentError(id, failure.message)
                        }
                    }
                    val status = chat(id).summary.navigationStatus
                    if (status == NavigationStatus.Working || status == NavigationStatus.Attention) finish(id)
                    if (outcome?.isSuccess == true) resumeQueuedSend(chat(id))
                }
            },
        )
        changeNavigationStatus(id, NavigationStatus.Working)
        screen.update {
            withProjectsSessions(
                if (it.chat?.id == id) it.copy(chat = chat(id).summary, activity = remote.activity(id) ?: Activity.Sending)
                else it,
            )
        }
    }

    private fun reportChatSaveError(id: String) {
        updateChat(id) { it.copy(summary = it.summary.copy(storageError = SaveError)) }
        if (screen.value.chat?.id == id) screen.update { it.copy(chat = chat(id).summary) }
    }

    private suspend fun reconcileFailedEdit(submitted: MessageEditDraft) {
        val chatId = submitted.sessionId
        val storage = persistence ?: return
        val current = workspace.chats.firstOrNull { it.summary.id == chatId }?.messageEditDraft ?: return
        if (current.targetMessageId != submitted.targetMessageId) return
        val source = try {
            storage.referenceSource(chatId, current.targetMessageId)
        } catch (failure: StudioRepositoryException) {
            reportChatSaveError(chatId)
            return
        }
        if (source?.revisionId == current.baseRevisionId &&
            (source.message as? ChatHistoryEntry.User)?.delivery == ChatHistoryEntry.Delivery.Failed
        ) return
        rememberDraft(editor.value)
        if (snapshots.saveNow(workspace).isFailure) {
            reportChatSaveError(chatId)
            return
        }
        val edit = chat(chatId).messageEditDraft ?: return
        updateChat(chatId) { it.copy(messageEditConflict = true) }
        if (screen.value.chat?.id == chatId) {
            restoreNormalDraft(chatId)
            screen.update { it.copy(conflictedEditText = edit.body?.originalReferenceText() ?: edit.text) }
        }
    }

    private fun consumeSubmittedDraft(draft: Draft, submittedChat: AuroraChat, fromBootstrap: Boolean) {
        val id = submittedChat.summary.id
        if (workspace.chats.none { it.summary.id == id }) return
        rememberDraft(editor.value)
        val submittedFiles = submittedChat.attachments.toSet()
        updateChat(id) { chat ->
            val sameBody = chat.draft == draft.text && chat.messageBody == draft.references?.body
            val text = if (sameBody) "" else chat.draft
            val body = chat.messageBody.takeUnless { sameBody }
            val files = chat.attachments - submittedFiles
            val remaining = if (chat.draftRevision == submittedChat.draftRevision) {
                // SQLite has already consumed this revision.
                chat.copy(
                    draft = text, attachments = files, messageBody = body,
                    draftSelectionStart = if (sameBody) 0 else chat.draftSelectionStart.coerceAtMost(body?.selectionLength() ?: text.length),
                    draftSelectionEnd = if (sameBody) 0 else chat.draftSelectionEnd.coerceAtMost(body?.selectionLength() ?: text.length),
                )
            } else {
                chat.editDraft(text, files, body)
            }
            remaining.copy(persistedThroughDomain = true)
        }
        editor.update { current ->
            // Selection changes from focusing the newly created editor do not edit the submitted text.
            val submittedSelection = current.copy(selectionStart = draft.selectionStart, selectionEnd = draft.selectionEnd)
            if (submittedSelection == draft) Draft(id) else current
        }
        finishDraftSubmission(id, focusComposer = fromBootstrap)
        save()
    }

    private fun finishDraftSubmission(id: String, focusComposer: Boolean = false) {
        screen.update { state ->
            if (id !in state.submittingDrafts) state
            else state.copy(
                submittingDrafts = state.submittingDrafts - id,
                composerFocusAfterBootstrap = state.composerFocusAfterBootstrap.takeUnless {
                    it == id && (!focusComposer || state.subagentConversation != null)
                },
                attachments = workspace.chats.firstOrNull { it.summary.id == id && state.chat?.id == id }?.let { chat ->
                    chat.activeAttachments()
                } ?: state.attachments,
            )
        }
    }

    private fun observeBackground(id: String) {
        remoteTurns?.observeBackground(
            id,
            render = { renderBackgroundTurn(id, it) },
            onFailure = { if (it is StudioRepositoryException) reportStorageError() },
        )
    }

    private fun renderBackgroundTurn(id: String, turn: BackgroundChatTurn?) {
        if (workspace.chats.none { it.summary.id == id }) return
        val reply = turn?.reply?.display() as? Reply
        if (reply != null) {
            updateChat(id) { it.copy(persistedThroughDomain = true) }
            putMessage(id, reply)
        }
        val remote = checkNotNull(remoteTurns)
        if (workspace.selectedId != id || screen.value.chat?.id != id) {
            if (!remote.isRunning(id) && id !in turns) {
                val status = when {
                    remote.request(id) != null -> NavigationStatus.Attention
                    reply != null -> NavigationStatus.Unread
                    chat(id).summary.navigationStatus == NavigationStatus.Attention -> null
                    else -> return
                }
                if (changeNavigationStatus(id, status)) {
                    screen.update(::withProjectsSessions)
                    save()
                }
            }
            return
        }
        val messages = history(selected)
        if (reply != null) workspaceFiles.refresh(listOfNotNull(screen.value.live) + messages)
        screen.update {
            it.copy(
                messages = withUncommitted(id, messages),
                request = remote.request(id) ?: turns[id]?.request,
                activity = remote.activity(id) ?: turns[id]?.activity ?: Activity.Idle,
                fileGroups = workspaceFiles.groups(it.fileSearch),
            )
        }
    }

    private fun renderRemoteTurn(id: String, turn: ChatTurn) {
        if (!chat(id).persistedThroughDomain) updateChat(id) { it.copy(persistedThroughDomain = true) }
        val visible = workspace.selectedId == id && screen.value.chat?.id == id
        if (uncommitted(id).any { it.id == turn.user.id }) dropUncommitted(id, turn.user.id)
        putMessage(id, turn.user.display() as User)
        if (!turn.running) {
            finish(id, turn.reply?.display() as? Reply)
            return
        }
        val waiting = (turn.permission != null || turn.questionnaire != null) && remoteTurns?.isStopping(id) != true
        val status = if (waiting) NavigationStatus.Attention else NavigationStatus.Working
        val navigationChanged = changeNavigationStatus(id, status)
        if (navigationChanged) save()
        if (!visible) {
            if (navigationChanged) screen.update(::withProjectsSessions)
            return
        }
        val reply = remoteTurns?.reply(id)
        if (reply != null) renderer.update(id, reply.id, reply.text)
        val messages = withUncommitted(id, history(selected))
        workspaceFiles.refresh(listOfNotNull(reply) + messages)
        screen.update {
            val next = it.collapseWorkAfterInterim(reply).copy(
                chat = selected.summary, messages = messages, live = reply, request = remoteTurns?.request(id),
                activity = remoteTurns?.activity(id) ?: Activity.Running, attachments = selected.activeAttachments(),
                fileGroups = workspaceFiles.groups(it.fileSearch),
            )
            if (navigationChanged) withProjectsSessions(next) else next
        }
    }

    private suspend fun summaryForPrompt(chat: AuroraChat, text: String): Chat? {
        if (!chat.summary.isUntitled) return chat.summary
        val title = ChatPrompt.title(text, chat.attachments.firstOrNull()?.name)
        val store = projectsSessionsStore
        store?.dispatch(SessionAction.Rename(chat.summary.id, title))?.getOrThrow()
        return if (store?.state?.value?.renameError == null) chat.summary.copy(title = title)
        else {
            reportStorageError()
            null
        }
    }

    private fun newTurn(prompt: User, previous: Reply? = null): AuroraTurn {
        val id = workspace.selectedId
        if (previous != null) {
            updateChat(id) { chat -> chat.copy(messages = chat.messages.filterNot { it.id == previous.id }) }
        }
        val turn = AuroraTurn(prompt, this, scope, id, previous?.id ?: nextId())
        turns[id] = turn
        return turn
    }

    private fun resumeQueuedSend(chat: AuroraChat) {
        val remote = remoteTurns ?: return
        val id = chat.summary.id
        if (remote.isRunning(id) || screen.value.isPromptBlockedBySecurityMode(chat.summary)) return
        val messages = chat.messages.filterIsInstance<User>()
        if (messages.any { it.delivery == Delivery.Failed && !it.retryAllowed }) return
        val queued = messages.lastOrNull { it.resumeQueuedSend && it.retryAllowed && it.delivery == Delivery.Failed } ?: return
        val revision = queued.revisionId ?: return
        startEngineTurn(remote, id, RemoteChatTurns.Submission.Retry(queued.id, revision))
    }

    private fun retry(id: String, expectedFailedRevisionId: Long?) {
        if (screen.value.isPromptBlockedBySecurityMode(selected.summary)) return
        val message = findMessage(id)
        if ((message as? User)?.retryAllowed == false || (message as? Reply)?.retryAllowed == false) return
        remoteTurns?.let { remote ->
            if (message is User && message.delivery == Delivery.Failed && !message.answers) {
                val revisionId = expectedFailedRevisionId ?: return
                if (message.revisionId != revisionId) return
                startEngineTurn(remote, workspace.selectedId, RemoteChatTurns.Submission.Retry(id, revisionId))
            }
            return
        }
        val turn = turns[workspace.selectedId]
        if (turn != null) {
            if (message is User && message.answers && message.delivery == Delivery.Failed) turn.retryAnswer(message)
            return
        }
        when {
            message is User && message.delivery == Delivery.Failed -> retryUser(message)
            message is Reply && message.status == ReplyStatus.Failed -> {
                val prompt = findMessage(message.promptId) as? User ?: return
                newTurn(prompt, message).resumeExecution(message)
            }
        }
    }

    private fun retryUser(message: User) {
        if (!message.answers) {
            newTurn(message).sendPrompt()
            return
        }
        val prompt = findMessage(message.promptId) as? User ?: return
        val previous = selected.messages.filterIsInstance<Reply>().firstOrNull { it.promptId == prompt.id }
        newTurn(prompt, previous).restoreAnswer(previous, message)
    }

    private suspend fun editMessage(id: String, discardCurrent: Boolean = false) {
        val chatId = selected.summary.id
        if (chatId in screen.value.submittingDrafts) return
        screen.update { it.copy(submittingDrafts = it.submittingDrafts + chatId) }
        try {
            performMessageEdit(id, discardCurrent)
        } finally {
            finishDraftSubmission(chatId)
        }
    }

    private suspend fun performMessageEdit(id: String, discardCurrent: Boolean) {
        val message = (findMessage(id) as? User)?.takeUnless(User::answers) ?: return
        if (message.delivery == Delivery.Failed && !message.retryAllowed) {
            screen.update { it.copy(storageError = "Повторная отправка этого сообщения недоступна") }
            return
        }
        if (message.delivery != Delivery.Failed && selected.messageEditDraft != null) {
            screen.update { it.copy(storageError = "Завершите текущее редактирование") }
            return
        }
        if (message.delivery == Delivery.Failed) {
            val current = selected.messageEditDraft
            if (current?.targetMessageId == id) return
            val base = message.revisionId ?: run {
                screen.update { it.copy(storageError = "Исходное сообщение недоступно") }
                return
            }
            rememberDraft(editor.value)
            if (snapshots.saveNow(workspace).isFailure) {
                reportChatSaveError(selected.summary.id)
                return
            }
            val chatId = selected.summary.id
            val previous = chat(chatId).messageEditDraft
            if (previous != null && !discardCurrent && !editMatchesOriginal(previous)) {
                screen.update { it.copy(pendingEditMessageId = id) }
                return
            }
            // Capture and persist any text entered while the original was being checked.
            val checkedEditor = editor.value
            rememberDraft(checkedEditor)
            if (previous != null && chat(chatId).messageEditDraft != previous && !discardCurrent) {
                screen.update { it.copy(pendingEditMessageId = id) }
                return
            }
            if (snapshots.saveNow(workspace).isFailure) {
                reportChatSaveError(chatId)
                return
            }
            val source = persistence?.let { screen.readStored { it.referenceSource(chatId, id, base) } }
            val original = source?.message as? ChatHistoryEntry.User
            if (persistence != null && (source?.revisionId != base || original == null || original.delivery != ChatHistoryEntry.Delivery.Failed)) {
                screen.update { it.copy(storageError = "Исходное сообщение недоступно") }
                return
            }
            val text = original?.text ?: message.text
            val body = original?.messageBody ?: message.references?.body
            val files = original?.files ?: message.files.map {
                it.forTurn().copy(storageId = it.catalogSnapshotId ?: it.storedAttachmentId)
            }
            val descriptions = if (original == null) message.files.associate { it.id to it.description }
            else files.associate { file ->
                val snapshot = original.sentAttachments.firstOrNull { it.metadata.fileId == file.id }
                file.id to if (snapshot != null) snapshot.metadata.description else file.source?.description
            }
            val now = Clock.System.now().toEpochMilliseconds()
            val edit = MessageEditDraft(
                chatId, id, base, nextId(), text, body, files,
                body?.selectionLength() ?: text.length, body?.selectionLength() ?: text.length,
                now, now, descriptions,
            )
            updateChat(chatId) { it.copy(messageEditDraft = edit, messageEditConflict = false) }
            if (snapshots.saveNow(workspace).isFailure) {
                updateChat(chatId) { it.copy(messageEditDraft = previous, messageEditConflict = previous != null && screen.value.conflictedEditText != null) }
                reportChatSaveError(chatId)
                return
            }
            editor.value = Draft(chatId, edit.text, edit.body?.displayReferences(), id, true, edit.selectionStart, edit.selectionEnd)
            screen.update { it.copy(attachments = chat(chatId).activeAttachments(), pendingEditMessageId = null, conflictedEditText = null) }
            return
        }
        val files = screen.readStored { message.files.map { it.withContent(persistence) } } ?: return
        editor.update { it.copy(
                text = message.text, references = message.references, editingMessageId = message.id,
                replacesFailedMessage = uncommitted(selected.summary.id).any { item -> item.id == id && item.delivery == Delivery.Failed },
            ) }
        attachments(files)
    }

    private suspend fun editMatchesOriginal(edit: MessageEditDraft): Boolean {
        val entry = persistence?.let { screen.readStored { it.referenceSource(edit.sessionId, edit.targetMessageId, edit.baseRevisionId) } }
        val originalDomain = entry?.message as? ChatHistoryEntry.User
        if (originalDomain != null) {
            if (edit.text != originalDomain.text || edit.body != originalDomain.messageBody ||
                edit.attachments.size != originalDomain.files.size
            ) return false
            return edit.attachments.zip(originalDomain.files).all { (current, file) ->
                val snapshot = originalDomain.sentAttachments.firstOrNull { it.metadata.fileId == file.id }
                val description = if (snapshot != null) snapshot.metadata.description else file.source?.description
                current.id == file.id && current.storageId == file.storageId && current.name == file.name &&
                    edit.attachmentDescriptions[current.id] == description && current.transferMode == file.transferMode
            }
        }
        val visible = findMessage(edit.targetMessageId) as? User
        val original = visible?.takeIf { it.revisionId == edit.baseRevisionId } ?: return false
        if (edit.text != original.text || edit.body != original.references?.body || edit.attachments.size != original.files.size) return false
        return edit.attachments.zip(original.files).all { (current, file) ->
            current.id == file.id && current.storageId == (file.catalogSnapshotId ?: file.storedAttachmentId) &&
                current.name == file.name && edit.attachmentDescriptions[current.id] == file.description &&
                (current.transferMode == io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentTransferMode.ResourceLink) == file.deferredReading
        }
    }

    private suspend fun cancelMessageEdit() {
        val draft = editor.value
        val chatId = draft.chatId ?: return
        if (chatId in screen.value.submittingDrafts) return
        if (!draft.replacesFailedMessage) {
            editor.update { it.copy(editingMessageId = null) }
            return
        }
        rememberDraft(draft)
        if (snapshots.saveNow(workspace).isFailure) {
            reportChatSaveError(chatId)
            return
        }
        val edit = chat(chatId).messageEditDraft ?: return
        updateChat(chatId) { it.copy(messageEditDraft = null) }
        if (snapshots.saveNow(workspace).isFailure) {
            updateChat(chatId) { it.copy(messageEditDraft = edit) }
            reportChatSaveError(chatId)
            return
        }
        restoreNormalDraft(chatId)
    }

    private suspend fun discardConflictedEdit() {
        val chatId = screen.value.chat?.id ?: return
        val current = chat(chatId)
        val edit = current.messageEditDraft?.takeIf { current.messageEditConflict } ?: return
        rememberDraft(editor.value)
        if (snapshots.saveNow(workspace).isFailure) {
            reportChatSaveError(chatId)
            return
        }
        updateChat(chatId) { it.copy(messageEditDraft = null, messageEditConflict = false) }
        if (snapshots.saveNow(workspace).isFailure) {
            updateChat(chatId) { it.copy(messageEditDraft = edit, messageEditConflict = true) }
            reportChatSaveError(chatId)
            return
        }
        screen.update { it.copy(conflictedEditText = null) }
    }

    private fun restoreNormalDraft(chatId: String) {
        val chat = chat(chatId)
        if (screen.value.chat?.id == chatId) {
            editor.value = Draft(
                chatId, chat.draft, chat.messageBody?.displayReferences(),
                selectionStart = chat.draftSelectionStart.coerceIn(0, chat.messageBody?.selectionLength() ?: chat.draft.length),
                selectionEnd = chat.draftSelectionEnd.coerceIn(0, chat.messageBody?.selectionLength() ?: chat.draft.length),
            )
            screen.update {
                it.copy(attachments = chat.attachments, referenceJump = null, referenceUnavailable = false)
            }
        }
    }

    private suspend fun openAttachmentLink(target: String) {
        val path = FileLinkPath.withoutLocation(target)
        if (path.isBlank()) return
        val id = path.substringAfter(':', path)
        val known = workspaceFiles.find(id) ?: workspaceFiles.findByPath(target)
        if (known != null) {
            openLinkedAttachment(known)
            return
        }

        val projectId = screen.value.takeIf { it.sessionBootstrap == null }?.chat?.projectId
        val referenced = withContext(defaultDispatcher) { importAttachment?.readAttachmentLink(target, projectId) }
            ?.getOrNull()
        if (referenced != null) {
            val file = referenced.file.display()
            if (referenced.previewAvailable) openViewer(file) else requestExternalFileOpen(file)
        } else {
            val attachment = workspaceFiles.findByName(target)
            if (attachment == null) openViewer(null) else openLinkedAttachment(attachment)
        }
    }

    private suspend fun openLinkedAttachment(file: File) {
        val limit = attachmentLinkPreviewLimit(file.name, file.mimeType)
        val oversized = file.sourceSizeBytes?.let { it > limit } == true
        if (file.htmlVersion != null || !oversized && (file.canPreview || file.isHtml)) {
            openViewer(file)
        } else if (file.deferredReading && (file.originalUri != null || file.managedCopyPath != null)) {
            requestExternalFileOpen(file)
        } else {
            loadAttachment(file)?.let(::requestExternalFileOpen)
        }
    }

    private fun requestExternalFileOpen(file: File) {
        screen.update {
            if (it.fileToOpenExternally != null || file.openId in it.removedAttachmentLinks) it
            else it.copy(fileToOpenExternally = file)
        }
    }

    private suspend fun openViewer(file: File?, htmlPreviewSize: AttachmentViewerState.HtmlPreviewSize? = null) {
        val opened = if (file?.isHtml == true) workspaceFiles.storedHtml(file) ?: file else loadAttachment(file)
        markdownViewer?.dispatch(MarkdownViewerAction.AttachmentOpened(screen.value.chat?.id, opened))
        val document = markdownViewer?.state?.value
        screen.update {
            it.copy(attachmentViewer = document?.let { AttachmentViewerState.Markdown(it) }
                ?: opened?.let { AttachmentViewerState.Preview(it, htmlPreviewSize = htmlPreviewSize) })
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun closeViewer() {
        val state = screen.value
        val opened = state.attachmentViewer
        val document = (opened as? AttachmentViewerState.Markdown)?.document
        val chatId = state.chat?.id
        if (opened is AttachmentViewerState.Preview && opened.file.isHtml && chatId != null &&
            stagedHtmlMarkup.isNotEmpty() && hasAttachmentDraft(chatId)
        ) {
            val markup = stagedHtmlMarkup.values.toList()
            val metadata = markup.map(StagedHtmlMarkup::metadata)
            val updatedIds = metadata.mapTo(mutableSetOf()) { it.fileId }
            val replacedPng = editor.value.body().htmlMarkup
                .filter { it.fileId in updatedIds }.mapNotNullTo(mutableSetOf()) { it.pngFileId }
            val files = chat(chatId).activeAttachments().filterNot { it.id in replacedPng } +
                markup.flatMap(StagedHtmlMarkup::files)
            editReferenceDraft(chatId) { draft ->
                val body = draft.body()
                draft.withBody(body.copy(htmlMarkup = body.htmlMarkup.filterNot { it.fileId in updatedIds } + metadata))
            }
            attachments(files.distinctBy(File::id))
            stagedHtmlMarkup.clear()
        }
        if (document == null) openViewer(null)
        else markdownViewer?.dispatch(MarkdownViewerAction.CloseTop(document.current.id))
    }

    private suspend fun saveAttachment(file: File?) {
        if (screen.value.artifactToSave != null) return
        val opened = loadAttachment(file) ?: return
        screen.update { it.copy(artifactToSave = opened) }
    }

    private fun loadHtmlPreview(action: AiStudioAction.LoadHtmlPreview) {
        if (!action.file.isHtml) return
        val file = workspaceFiles.storedHtml(action.file) ?: action.file
        htmlPreviewJobs.remove(action.key)?.cancel()
        screen.update { it.copy(htmlPreviews = it.htmlPreviews + (action.key to HtmlPreviewState.Loading)) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val loaded = try {
                val opened = withContext(defaultDispatcher) { file.withContent(persistence) }
                val source = opened.previewText()
                when {
                    opened.htmlVersionEvicted -> HtmlPreviewState.Evicted
                    source != null && (source.isNotEmpty() || opened.htmlVersion != null) ->
                        HtmlPreviewState.Ready(source, opened.htmlVersion)
                    else -> HtmlPreviewState.Failed
                }
            } catch (failure: StudioRepositoryException) {
                HtmlPreviewState.Failed
            }
            if (htmlPreviewJobs[action.key] == coroutineContext[Job]) {
                screen.update { it.copy(htmlPreviews = it.htmlPreviews + (action.key to loaded)) }
                htmlPreviewJobs.remove(action.key)
            }
        }
        htmlPreviewJobs[action.key] = job
        job.start()
    }

    private fun releaseHtmlPreview(key: String) {
        htmlPreviewJobs.remove(key)?.cancel()
        screen.update { it.copy(htmlPreviews = it.htmlPreviews - key) }
    }

    private suspend fun loadAttachment(file: File?): File? {
        if (file == null || file.openId in screen.value.removedAttachmentLinks) return null
        return try {
            val stored = if (file.deferredReading && file.storedAttachmentId == null && persistence != null) {
                val sessionId = screen.value.chat?.id ?: return null
                persistence.listFiles(sessionId).firstOrNull { it.id == file.id && it.deferredReading } ?: return null
            } else file
            val loaded = stored.withContent(persistence)
            screen.update { it.copy(attachmentLoadFailures = it.attachmentLoadFailures - file.openId) }
            loaded
        } catch (_: StudioRepositoryException) {
            screen.update { it.copy(attachmentLoadFailures = it.attachmentLoadFailures + file.openId) }
            null
        }
    }

    private fun findMessage(id: String?): Message? = screen.value.messages.firstOrNull { it.id == id }

    private fun findArtifact(replyId: String, fileId: String): File? {
        val reply = screen.value.live?.takeIf { it.id == replyId } ?: findMessage(replyId) as? Reply ?: return null
        return reply.artifacts.firstOrNull { it.id == fileId } ?: reply.steps.asSequence()
            .flatMap { it.events }.flatMap { it.files }.firstOrNull { it.id == fileId }
    }

    internal fun nextId(): String {
        if (persistence != null) return kotlin.uuid.Uuid.random().toString()
        workspace = workspace.copy(serial = workspace.serial + 1)
        return "aurora-${workspace.serial}"
    }

    internal fun putMessage(chatId: String, message: Message) {
        updateChat(chatId) { chat ->
            val index = chat.messages.indexOfFirst { it.id == message.id }
            val history = if (index < 0) listOf(message) + chat.messages else chat.messages.toMutableList().apply {
                set(index, message)
            }
            chat.copy(messages = history)
        }
    }

    internal fun changed(chatId: String, structural: Boolean) {
        val turn = turns[chatId] ?: return
        rememberReply(chatId, turn.reply, deferSave = !structural)
        if (structural) changeNavigationStatus(chatId, turn.workState.toNavigationStatus())
        if (chatId != workspace.selectedId && structural) screen.update(::withProjectsSessions)
        if (chatId == workspace.selectedId) {
            requestRender(turn)
            val messages = if (structural) withUncommitted(chatId, history(selected)) else screen.value.messages
            if (structural) workspaceFiles.refresh(messages)
            screen.update {
                val next = it.collapseWorkAfterInterim(turn.reply).copy(
                    chat = selected.summary,
                    messages = messages, live = turn.reply, request = turn.request, activity = turn.activity,
                    fileGroups = if (structural) workspaceFiles.groups(it.fileSearch) else it.fileGroups,
                    attachments = selected.activeAttachments(),
                )
                if (structural) withProjectsSessions(next) else next
            }
        }
        if (structural) save()
    }

    internal fun streamText(chatId: String, reply: Reply) {
        rememberReply(chatId, reply, deferSave = true)
        if (chatId == workspace.selectedId) requestRender(turns[chatId], reply)
    }

    private fun rememberReply(chatId: String, reply: Reply?, deferSave: Boolean) {
        if (chat(chatId).interrupted === reply) return
        updateChat(chatId) { it.copy(interrupted = reply) }
        if (deferSave) saveRequests.trySend(Unit)
    }

    private fun requestRender(turn: AuroraTurn?, reply: Reply? = turn?.reply) {
        if (renderOwner !== turn || reply == null) {
            renderer.reset()
            stream.value = LiveText()
        }
        renderOwner = turn
        if (turn == null || reply == null) {
            return
        }
        renderer.update(turn, reply.id, reply.text)
    }

    internal fun finish(chatId: String, reply: Reply? = null) {
        if (reply != null) {
            if (chatId == workspace.selectedId) {
                reply.historyContent?.finalDocument = renderer.finish(reply.text)
            }
            putMessage(chatId, reply)
        }
        turns.remove(chatId)
        updateChat(chatId) { chat ->
            val atTail = chatId == workspace.selectedId && chat.anchor == Anchor()
            val workState = when {
                hasRunningSubagents(chatId, reply) -> SessionWorkState.Working
                reply?.status == ReplyStatus.Completed && !atTail -> SessionWorkState.Waiting
                else -> SessionWorkState.Idle
            }
            chat.copy(
                interrupted = null,
                summary = chat.summary.copy(navigationStatus = workState.toNavigationStatus()),
            )
        }
        val messages = if (chatId == workspace.selectedId) withUncommitted(chatId, history(selected)) else null
        if (messages != null) {
            renderer.reset()
            renderOwner = null
            workspaceFiles.refresh(messages)
        }
        screen.update {
            val next = if (messages == null) it else {
                it.copy(
                    chat = selected.summary, messages = messages, live = null, request = remoteTurns?.request(chatId),
                    activity = remoteTurns?.activity(chatId) ?: Activity.Idle, fileGroups = workspaceFiles.groups(it.fileSearch),
                )
            }
            val updated = withProjectsSessions(next)
            if (reply != null && reply.status != ReplyStatus.Working) updated.collapseWork(reply.id) else updated
        }
        // The completed screen revision already owns the full final document. Keep the last
        // live revision until a new turn/chat replaces it, so collectors cannot see a blank handoff.
        save()
        if (messages != null && persistence != null) enqueue {
            if (screen.value.chat?.id == chatId) workspaceFiles.refreshCatalog(screen, persistence)
        }
    }

    internal fun event(command: () -> Unit) = enqueue { command() }

    /** A finished turn still keeps the session Working while its subagents are running. */
    private fun hasRunningSubagents(chatId: String, reply: Reply?): Boolean {
        val launching = reply?.steps?.any { step ->
            step.events.any { it.isSubagentLaunch() && it.status == StepStatus.Current }
        } == true
        if (launching) return true
        val state = screen.value
        return chatId == state.chat?.id && state.protocolSubagents.values.any { it.status == StepStatus.Current }
    }

    private fun syncSubagentWorkState(chatId: String, children: Map<String, AiStudioScreenState.SubagentConversation>) {
        if (workspace.chats.none { it.summary.id == chatId }) return
        if (chatId in turns || remoteTurns?.isRunning(chatId) == true) return
        val status = when {
            children.values.any { it.status == StepStatus.Current } -> NavigationStatus.Working
            chat(chatId).summary.navigationStatus == NavigationStatus.Working -> null
            else -> return
        }
        if (changeNavigationStatus(chatId, status)) {
            screen.update(::withProjectsSessions)
            save()
        }
    }

    private fun chat(id: String): AuroraChat = workspace.chats.first { it.summary.id == id }

    private fun changeNavigationStatus(id: String, status: NavigationStatus?): Boolean {
        if (chat(id).summary.navigationStatus == status) return false
        updateChat(id) { it.copy(summary = it.summary.copy(navigationStatus = status)) }
        return true
    }

    private fun updateChat(id: String, transform: (AuroraChat) -> AuroraChat) {
        workspace = workspace.copy(chats = workspace.chats.map { if (it.summary.id == id) transform(it) else it })
    }

    private fun history(chat: AuroraChat): List<Message> {
        val mockId = chat.mockId ?: chat.summary.id
        val initial = fixture.getOrPut(mockId) { AuroraMock.history(mockId) }
        val messages = if (expandedReplies.isEmpty()) chat.messages else chat.messages.map { source ->
            expandedReplies[chat.summary.id to source.id]?.takeIf { it.first === source }?.second ?: source
        }
        return if (messages.isEmpty()) initial else messages + initial
    }

    internal fun mockSessionId(id: String): String = chat(id).mockId ?: id

    private fun rememberDraft(draft: Draft) {
        val id = draft.chatId ?: return
        val previous = workspace.chats.firstOrNull { it.summary.id == id } ?: return
        val edit = previous.messageEditDraft
        val previousBody = if (draft.replacesFailedMessage) edit?.body else previous.messageBody
        val body = draft.references?.body ?: previousBody?.let {
            ChatMessageBody(content = listOf(ChatMessageBody.Node.Text(draft.text)))
        }
        if (draft.replacesFailedMessage) {
            if (edit == null || edit.targetMessageId != draft.editingMessageId) return
            if (edit.text != draft.text || edit.body != body || edit.selectionStart != draft.selectionStart ||
                edit.selectionEnd != draft.selectionEnd
            ) updateChat(id) {
                it.copy(messageEditDraft = edit.copy(
                    text = draft.text, body = body, revision = nextId(), updatedAt = Clock.System.now().toEpochMilliseconds(),
                    selectionStart = draft.selectionStart.coerceIn(0, draft.selectionLength()),
                    selectionEnd = draft.selectionEnd.coerceIn(0, draft.selectionLength()),
                ))
            }
        } else if (previous.draft != draft.text || previous.messageBody != body ||
            previous.draftSelectionStart != draft.selectionStart || previous.draftSelectionEnd != draft.selectionEnd
        ) {
            updateChat(id) { it.editDraft(
                text = draft.text, body = body,
                selectionStart = draft.selectionStart.coerceIn(0, draft.selectionLength()),
                selectionEnd = draft.selectionEnd.coerceIn(0, draft.selectionLength()),
            ) }
        }
    }

    private fun save() {
        rememberDraft(editor.value)
        snapshots.schedule(workspace)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun restore(): AuroraWorkspace = try {
        val restored = snapshots.restore()
        projectsSessionsStore?.let { store ->
            store.dispatch(PanelAction.Load).getOrThrow()
            store.dispatch(SessionAction.Select(restored.selectedId)).getOrThrow()
        }
        restored
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // This workspace is temporary. Never replace a snapshot we could not read.
        snapshots.close()
        screen.update {
            it.copy(storageError = RestoreError)
        }
        snapshots.emptyWorkspace()
    }

    private fun AiStudioScreenState.collapseWorkAfterInterim(reply: Reply?): AiStudioScreenState {
        if (reply?.status != ReplyStatus.Working) return this
        val completed = reply.steps.filter { it.status != StepStatus.Current && it.result != null && it.events.isNotEmpty() }
        if (completed.isEmpty()) return this

        val previous = live?.takeIf { it.id == reply.id }?.steps.orEmpty().associateBy { it.id }
        // Completed stages auto-collapse; a later manual re-expand is respected because the step
        // is no longer "newly completed" once its prior snapshot already carries the result.
        val newlyCompleted = completed.filter { step ->
            val prior = previous[step.id]
            prior?.result == null || prior.status == StepStatus.Current
        }
        if (newlyCompleted.isEmpty()) return this
        val stages = newlyCompleted.map { "${reply.id}/${it.id}" }
        val standaloneEvents = newlyCompleted.mapNotNull { step ->
            step.events.singleOrNull()?.let { event -> "${reply.id}/${step.id}/${event.id}" }
        }
        return copy(expandedSteps = expandedSteps - stages, expandedEvents = expandedEvents - standaloneEvents)
    }

    private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

    private data class BootstrapMcpSnapshot(
        val draftId: String,
        val engineId: String,
        val servers: List<AiStudioScreenState.McpServer>,
    )

    private companion object {
        const val RestoreError = "Не удалось восстановить диалоги. Изменения в этом сеансе не сохраняются."
        const val SaveError = "Не удалось сохранить диалог"
        const val WorkspaceSaveError = "Не удалось сохранить изменения в диалоге"
        const val ExternalFileOpenError = "Не удалось открыть файл"
        const val SaveInterval = 150L
        const val SaveRetryInterval = 5_000L
        const val MockTime = "14:04"
    }
}

private fun SessionMcpServer.toScreen(): AiStudioScreenState.McpServer = AiStudioScreenState.McpServer(
    name,
    when (connection) {
        SessionMcpConnectionState.Unknown -> AiStudioScreenState.McpServer.Status.Unknown
        SessionMcpConnectionState.Connected -> AiStudioScreenState.McpServer.Status.Connected
        SessionMcpConnectionState.Disconnected -> AiStudioScreenState.McpServer.Status.Disconnected
    },
)
