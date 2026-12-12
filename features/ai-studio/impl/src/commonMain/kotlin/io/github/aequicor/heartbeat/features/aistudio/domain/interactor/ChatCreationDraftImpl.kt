package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.mcp.api.McpExecutableUnavailableException
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey

import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.SessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatConfiguration
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatDraftState
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSecurityMode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatPrompt
import io.github.aequicor.heartbeat.features.aistudio.domain.model.PreparedChatSession
import io.github.aequicor.heartbeat.features.aistudio.domain.model.Project
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectStatus
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionBootstrapResult
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatDraftState.Selection
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions.Choice
import io.github.aequicor.heartbeat.features.aistudio.domain.repository.ProjectsSessionsRepository
import io.github.aequicor.heartbeat.features.aistudio.domain.util.rethrowCancellation
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReadException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class ChatCreationDraftImpl(
    private val projectId: ProjectId,
    private val projects: ProjectDataSource,
    private val sessions: SessionsDataSource,
    private val engines: ChatEngineDataSource,
    private val repository: ProjectsSessionsRepository,
    initial: ChatDraftState = ChatDraftState(),
    private val applyToChat: (suspend (ChatConfiguration) -> Unit)? = null,
    private val resumeExisting: (suspend () -> ChatEngineConversationDataSource)? = null,
) : ChatCreationDraft {

    private val mutex = Mutex()
    private val current = MutableStateFlow(initial)
    override val state = current.asStateFlow()
    private val candidateSession = MutableStateFlow<PreparedChatSession?>(null)
    private var candidate: PreparedChatSession?
        get() = candidateSession.value
        set(value) { candidateSession.value = value }
    private val acceptedSession = MutableStateFlow<PreparedChatSession?>(null)
    private var accepted: PreparedChatSession?
        get() = acceptedSession.value
        set(value) { acceptedSession.value = value }

    private var defaults: ChatConfiguration? = null
    private var useSavedConfiguration = applyToChat == null
    private var retryOperation: (suspend () -> Unit)? = null
    private var created = false
    private var existingConversation: ChatEngineConversationDataSource? = null

    suspend fun initialize() {
        if (applyToChat != null) return
        defaults = runCatching { sessions.lastConfiguration() }.rethrowCancellation()
            .onFailure { failure ->
                println("heartbeat.aistudio: не удалось прочитать сохранённую конфигурацию: ${failure.message ?: failure}")
            }
            .getOrNull()
        updateCatalog(engines.engines.first())
    }

    suspend fun observeCatalog(): Unit = coroutineScope {
        if (applyToChat == null) {
            launch { observeAcceptedSettings() }
            launch { observeCandidateSettings() }
        }
        engines.engines.collect { choices ->
            mutex.withLock { updateCatalog(choices) }
        }
    }

    private suspend fun observeAcceptedSettings() {
        acceptedSession.collectLatest { session ->
            session?.settingsUpdates?.collect {
                mutex.withLock {
                    if (session === accepted && !created) {
                        val draft = current.value
                        current.value = draft.copy(
                            securityMode = reconcileSecurityMode(session, draft.securityMode),
                            confirmedAgentSettings = session.agentSettings(),
                        )
                    }
                }
            }
        }
    }

    private suspend fun observeCandidateSettings() {
        candidateSession.collectLatest { session ->
            session?.settingsUpdates?.collect {
                mutex.withLock {
                    if (session === candidate && !created) {
                        current.value = current.value.copy(
                            options = session.settings,
                            settingsPreparation = session.settingsPreparation,
                        )
                    }
                }
            }
        }
    }

    private fun PreparedChatSession.agentSettings() = ChatAgentSettings(engineId, sessionId, settingsPreparation)

    private fun existingConversationFor(engine: Choice) =
        existingConversation.takeIf { engine.id == current.value.confirmed?.engine?.id }

    private suspend fun updateCatalog(choices: List<Choice>) {
        val saved = defaults
        val previous = choices.firstOrNull { it.id == saved?.engineId }
        if (previous != null && saved != null && useSavedConfiguration) {
            useSavedConfiguration = false
            val selection = Selection(
                previous,
                saved.model?.let { Choice(it, it) },
                saved.reasoning?.let { Choice(it, it) },
            )
            current.value = current.value.copy(engines = choices, confirmed = selection, securityMode = saved.securityMode)
            return
        }
        current.value = current.value.copy(engines = choices)
        val selected = current.value.confirmed
        if (applyToChat == null && selected != null && choices.none { it.id == selected.engine.id }) {
            release(accepted)
            accepted = null
            current.value = current.value.copy(
                confirmed = null, securityMode = null, securityModeError = null, confirmedAgentSettings = null,
            )
        }
        val editing = current.value.editing
        if (editing != null && choices.none { it.id == editing.engine.id }) discard()
    }

    override suspend fun chooseEngine(id: String) = command {
        val engine = current.value.engines.first { it.id == id }
        val draft = current.value
        if (draft.editing?.engine?.id == id && draft.options != null) return@command
        val confirmed = draft.confirmed?.takeIf { it.engine.id == id }
        if (confirmed != null && resumeExisting != null) {
            val conversation = existingConversation ?: resumeExisting.invoke()
            editExisting(engine, conversation)
            existingConversation = conversation
        } else {
            open(engine, confirmed?.configuration(), restore = false)
        }
    }

    @Throwable(CancellationException::class)
    override suspend fun chooseSecurityMode(
        value: String?, expectedSessionId: String?, expectedKey: AcpSettingKey?,
    ): Result<Unit> = command {
        var session = accepted
        val securityMode = checkNotNull(current.value.securityMode)
        if (expectedSessionId != null && session?.sessionId != expectedSessionId) {
            throw ChatTurnException("Сессия движка изменилась")
        }
        val actualReport = session?.settingsPreparation
        val actualKey = actualReport?.settings?.securityMode?.id?.let(actualReport::keyFor)
        if (expectedKey != null && actualKey != expectedKey) throw ChatTurnException("Список режимов изменился")
        if (session?.settingsPreparation?.manages(securityMode.configId) == true) {
            throw ChatTurnException("Режим агента задан в движке")
        }
        val wanted = value?.let(securityMode::choose) ?: securityMode
        current.value = current.value.copy(securityMode = wanted, securityModeError = null)
        try {
            if (wanted.pendingValue != null) {
                val configuration = checkNotNull(current.value.confirmed).configuration().copy(securityMode = wanted)
                sessions.rememberSecurityMode(configuration)
                defaults = configuration
            }
            if (value == null && (session == null || session.settings.securityMode?.choices.isNullOrEmpty())) {
                val selection = checkNotNull(current.value.confirmed)
                open(selection.engine, selection.configuration(), restore = true)
                session = checkNotNull(accepted)
            }
            if (session == null) return@command
            applySecurityMode(session, wanted)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            current.value = current.value.copy(securityModeError = failure.message ?: "Не удалось применить режим")
            throw failure
        }
    }

    override suspend fun chooseModel(id: String) = command {
        val editing = requireNotNull(current.value.editing)
        val model = requireNotNull(current.value.options?.model)
        val conversation = existingConversationFor(editing.engine)
        val preparation = if (conversation != null) conversation.settingsPreparation else candidate?.settingsPreparation
        if (preparation?.manages(model.id) == true) {
            throw ChatTurnException("Модель задана в движке")
        }
        val choice = requireNotNull(model.choice(id))
        if (conversation != null) {
            editExisting(editing.engine, conversation, choice)
            return@command
        }
        val level = editing.level.takeIf { editing.model?.id == id }
        current.value = current.value.copy(editing = editing.copy(model = choice, level = level))
        configure(id, level?.id, confirm = false)
    }

    @Throwable(CancellationException::class)
    override suspend fun setAgentSetting(
        sessionId: String, key: AcpSettingKey, value: SessionSettings.Value,
    ): Result<Unit> = mutex.withLock {
        val session = accepted?.takeIf { it.sessionId == sessionId }
            ?: return@withLock Result.failure(ChatTurnException("Сессия движка изменилась"))
        try {
            runCatching { session.setAgentSetting(key, value) }.rethrowCancellation()
        } finally {
            current.value = current.value.copy(confirmedAgentSettings = session.agentSettings())
        }
    }

    override suspend fun applyReasoning(id: String) = command {
        val editing = requireNotNull(current.value.editing)
        val reasoning = requireNotNull(current.value.options?.reasoning)
        val conversation = existingConversationFor(editing.engine)
        val preparation = if (conversation != null) conversation.settingsPreparation else candidate?.settingsPreparation
        if (preparation?.manages(reasoning.id) == true) {
            throw ChatTurnException("Уровень рассуждения задан в движке")
        }
        val choice = requireNotNull(reasoning.choice(id))
        current.value = current.value.copy(editing = editing.copy(level = choice))
        confirmSelection()
    }

    override suspend fun apply() = command {
        check(current.value.selectionComplete) { "Select an available model and reasoning level" }
        confirmSelection()
    }

    override suspend fun discardChanges(): Result<Unit> = command { discard() }

    override suspend fun retry() = mutex.withLock { retryOperation?.let { perform(it) } ?: Result.success(Unit) }

    override suspend fun create(prompt: String, firstAttachmentName: String?): Result<SessionBootstrapResult> = mutex.withLock {
        runCatching {
            if (!ChatPrompt.canSend(prompt, hasAttachments = firstAttachmentName != null, hasActiveTurn = false)) {
                return@runCatching SessionBootstrapResult.EmptyPrompt
            }
            val title = ChatPrompt.title(prompt, firstAttachmentName)
            check(applyToChat == null && !created && candidate == null)
            val session = accepted
            val securityMode = if (session == null) current.value.securityMode
            else reconcileSecurityMode(session, current.value.securityMode)
            current.value = current.value.copy(securityMode = securityMode)
            check(securityMode?.requiresUserChoice != true && current.value.securityModeError == null) { "Выберите режим агента" }
            val config = checkNotNull(current.value.confirmed).configuration().copy(securityMode = securityMode)
            if (session != null) {
                check(session.isAvailable && session.settings.model.matches(config.model) &&
                    session.settings.reasoning.matches(config.reasoning))
            }
            withContext(NonCancellable) {
                val saved = repository.createSessionInActiveProject(
                    projectId, title, Clock.System.now(), ChatConfiguration.Conversation(config, session?.sessionId),
                ) ?: return@withContext SessionBootstrapResult.ProjectUnavailable
                created = true
                accepted = null // Transfer ownership only after the local transaction commits.
                session?.trackContextUsage(saved.session.id.value.toString())
                SessionBootstrapResult.Created(saved.session, saved.project)
            }
        }.rethrowCancellation()
    }

    private suspend fun open(engine: Choice, previous: ChatConfiguration?, restore: Boolean) {
        release(candidate)
        candidate = null
        current.value = current.value.copy(
            editing = Selection(engine), options = null, settingsPreparation = null,
        )
        candidate = openCandidate(engine)
        configure(previous?.model, previous?.reasoning, restore)
    }

    private suspend fun openCandidate(engine: Choice): PreparedChatSession {
        val project = checkNotNull(projects.findById(projectId))
        check(project.status == ProjectStatus.ACTIVE)
        val directory = when (project) {
            is Project.WithDirectory -> requireNotNull(project.workingDirectory).toString()
            is Project.WithoutDirectory -> null
        }
        return engines.open(projectId, engine.id, directory)
    }

    private suspend fun editExisting(
        engine: Choice, conversation: ChatEngineConversationDataSource, requestedModel: Choice? = null,
    ) {
        val settings = conversation.settings
        val preparation = conversation.settingsPreparation
        if (preparation?.readFailure != null) throw preparation.readFailure
        val confirmed = current.value.confirmed
        val models = settings.model?.includingSavedModel(confirmed?.model)
        val activeModel = models?.current?.takeIf { models.currentConfirmed }
        val modelManaged = models != null && preparation?.manages(models.id) == true
        val selected = when {
            requestedModel != null -> models.choice(requestedModel.id)
                ?: throw ChatTurnException("Список моделей изменился")
            modelManaged -> models.choice(activeModel)
            else -> models.choice(confirmed?.model?.id)
        }
        val nextModel = selected?.id?.takeUnless { it == activeModel }
        val reasoning = if (nextModel == null) settings.reasoning else previewReasoning(engine, nextModel)
        val previous = current.value.editing?.takeIf { it.engine.id == engine.id && it.model?.id == selected?.id }
        val savedLevel = confirmed?.level.takeIf { confirmed?.model?.id == selected?.id }
        val level = previous?.level?.id ?: savedLevel?.id
        val selectedLevel = reasoning.choice(if (reasoning != null && preparation?.manages(reasoning.id) == true) {
            reasoning.current
        } else level)
        current.value = current.value.copy(
            editing = Selection(engine, selected, selectedLevel),
            options = settings.copy(model = models, reasoning = reasoning),
            settingsPreparation = preparation,
        )
    }

    private suspend fun previewReasoning(engine: Choice, modelId: String): ChatEngineOptions.Selector? {
        val session = candidate?.takeIf { it.engineId == engine.id } ?: run {
            release(candidate)
            candidate = null
            openCandidate(engine).also { candidate = it }
        }
        val model = session.settings.model ?: return null
        return when {
            model.currentConfirmed && model.current == modelId -> session.settings.reasoning
            model.choice(modelId) == null || session.settingsPreparation.manages(model.id) -> null
            else -> {
                val options = session.select(model.id, modelId)
                options.reasoning.takeIf { options.model?.current == modelId }
            }
        }
    }

    private suspend fun confirmSelection() {
        val draft = current.value
        val editing = requireNotNull(draft.editing)
        if (existingConversationFor(editing.engine) != null) {
            check(draft.selectionComplete)
            val confirmed = draft.confirmed
            val savedLevel = confirmed?.level.takeIf {
                draft.options?.reasoning == null && editing.model?.id == confirmed?.model?.id
            }
            val selection = editing.copy(level = editing.level ?: savedLevel)
            checkNotNull(applyToChat).invoke(selection.configuration())
            current.value = ChatDraftState(draft.engines, confirmed = selection)
        } else {
            configure(editing.model?.id, editing.level?.id, confirm = true)
        }
    }

    private suspend fun configure(model: String?, level: String?, confirm: Boolean) {
        val session = checkNotNull(candidate)
        var options = session.settings
        val modelSetting = options.model
        val fixedModel = modelSetting?.let { session.settingsPreparation.manages(it.id) } == true
        val wanted = modelSetting.choice(if (fixedModel) modelSetting.current else model)
        if (modelSetting != null && wanted != null && modelSetting.current != wanted.id) {
            options = session.select(modelSetting.id, wanted.id)
            check(options.model?.current == wanted.id)
        }
        val reasoning = options.reasoning
        val fixedReasoning = reasoning?.let { session.settingsPreparation.manages(it.id) } == true
        val wantedLevel = if (fixedReasoning) reasoning.current else level
        val selectedLevel = reasoning.choice(wantedLevel).takeIf { options.model == null || wanted != null }
        if (confirm && reasoning != null && selectedLevel != null && reasoning.current != selectedLevel.id) {
            options = session.select(reasoning.id, selectedLevel.id)
            check(options.reasoning?.current == selectedLevel.id)
        }
        val selection = requireNotNull(current.value.editing).copy(
            model = options.model.choice(if (fixedModel) options.model?.current else model),
            level = options.reasoning.choice(if (fixedReasoning) options.reasoning?.current else selectedLevel?.id),
        )
        val next = current.value.copy(
            editing = selection, options = options, busy = false, failed = false,
            settingsPreparation = session.settingsPreparation,
        )
        if (confirm && next.canConfirm && options.model.matches(selection.model?.id) &&
            options.reasoning.matches(selection.level?.id)) {
            applyToChat?.invoke(selection.configuration())
            val previousSecurityMode = current.value.securityMode.takeIf { current.value.confirmed?.engine?.id == session.engineId }
                ?: defaults?.takeIf { it.engineId == session.engineId }?.securityMode
            val securityMode = reconcileSecurityMode(session, previousSecurityMode)
            release(accepted)
            accepted = session
            candidate = null
            current.value = ChatDraftState(
                next.engines, confirmed = selection, securityMode = securityMode,
                confirmedAgentSettings = session.agentSettings(),
            )
            if (applyToChat == null && securityMode?.pendingValue != null) {
                applySecurityMode(session, securityMode)
            }
        } else current.value = next
    }

    @Throwable(Exception::class, CancellationException::class)
    private suspend fun applySecurityMode(session: PreparedChatSession, wanted: ChatSecurityMode) {
        val available = reconcileSecurityMode(session, wanted)
        current.value = current.value.copy(securityMode = available)
        val pending = available?.pendingValue ?: return
        try {
            val settings = session.select(available.configId, pending)
            val confirmed = ChatSecurityMode.reconcile(available, settings.securityMode)
            current.value = current.value.copy(securityMode = confirmed)
            check(confirmed?.confirmedValue == pending && confirmed.pendingValue == null && !confirmed.requiresUserChoice) {
                "Агент не подтвердил выбранный режим"
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            current.value = current.value.copy(securityModeError = failure.message ?: "Не удалось применить режим")
            throw failure
        }
    }

    private fun reconcileSecurityMode(session: PreparedChatSession, previous: ChatSecurityMode?): ChatSecurityMode? {
        val selector = session.settings.securityMode
        val id = selector?.id ?: previous?.configId
        val fixed = id != null && session.settingsPreparation.manages(id)
        return ChatSecurityMode.reconcile(previous.takeUnless { fixed && selector != null }, selector)
            ?.let { if (fixed) it.copy(pendingValue = null) else it }
    }

    private suspend fun command(operation: suspend () -> Unit): Result<Unit> =
        mutex.withLock {
            useSavedConfiguration = false
            perform(operation)
        }

    private suspend fun perform(operation: suspend () -> Unit): Result<Unit> {
        retryOperation = null
        current.value = current.value.copy(busy = true, failed = false, failureMessage = null)
        return try {
            runCatching { operation() }.rethrowCancellation().onFailure { failure ->
                retryOperation = operation
                val message = when (failure) {
                    is McpExecutableUnavailableException, is AcpSessionPreferencesReadException -> failure.message
                    else -> null
                }
                current.value = current.value.copy(failed = true, failureMessage = message)
            }
        } finally {
            current.value = current.value.copy(busy = false)
        }
    }

    private suspend fun discard() {
        release(candidate)
        candidate = null
        retryOperation = null
        current.value = current.value.copy(
            editing = null, options = null, busy = false, failed = false, failureMessage = null,
            settingsPreparation = null,
        )
    }

    suspend fun close() = mutex.withLock {
        try { release(candidate) } finally { release(accepted) }
    }

    private suspend fun release(session: PreparedChatSession?) {
        if (session != null) withContext(NonCancellable) { session.close() }
    }
}

private fun ChatEngineOptions.Selector?.choice(id: String?): Choice? = this?.choices?.firstOrNull { it.id == id }

private fun ChatEngineOptions.Selector?.matches(value: String?) =
    if (this == null) value == null else current == value && choice(value) != null

private fun ChatEngineOptions.Selector.includingSavedModel(saved: Choice?): ChatEngineOptions.Selector {
    if (saved == null || choice(saved.id) != null) return this
    return copy(choices = listOf(saved) + choices)
}
