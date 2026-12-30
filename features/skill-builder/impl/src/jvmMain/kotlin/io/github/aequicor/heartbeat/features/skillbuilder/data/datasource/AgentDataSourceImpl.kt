package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSubagents
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao.Companion.AcpRequestTimeout
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.ExecutionActivityMapper
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.activityTitle
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.isReasoningMarker
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.toSubagent
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DraftEngineLease
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toAnswerPictures
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toArtifactMap
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.AgentTurnRecovery
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallLimits
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.interrupted
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.safeToContinue
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.HypothesisPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.PreparationPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.PromptAttachmentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest as Request
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

@Suppress("LongParameterList") // The data source receives the store's four UI callbacks.
internal class AgentDataSourceImpl(
    private val facade: AiEngineFacade,
    private val dao: ExperimentDao,
    private val correction: ReplyCorrection,
    private val requests: (List<Request>) -> Unit,
    private val log: (String) -> Unit,
    private val progress: (ExecutionResult.Activity) -> Unit,
    private val publishSubagents: (List<Subagent>) -> Unit,
    private val ioDispatcher: CoroutineDispatcher,
    private val isDraftCopy: suspend (String) -> Boolean = { false },
    private val attachmentFiles: PromptAttachmentDataSource? = null,
    private val isExecutionView: (String) -> Boolean = { false },
    // One watchdog per request to the agent, so that its interruption budget starts again with each stage.
    private val watchdog: () -> ToolCallWatchdog = { ToolCallWatchdog() },
) : AgentDataSource {

    @Volatile
    private var active: TurnResources? = null
    private val delivery = Mutex()
    private val sent = MutableStateFlow<Set<Pair<String, String>>>(setOf())

    private companion object {
        const val SummaryOnly = "Return only a brief summary in the user's language. " +
            "Do not repeat the task, call tools or modify files. " +
            "If there is no result, explain why."
        const val MillisPerMinute = 60_000L
        const val NameLimit = 60
    }

    override val engines get() = facade.availableEngines.value.associate { it.id to it.name }

    override val engineCatalog: Flow<Map<String, String>> =
        facade.availableEngines.map { engines -> engines.associate { it.id to it.name } }

    private suspend fun connect(key: AiEngineKey): AiEngine {
        val engine = DraftEngineLease.engine(facade, key) ?: facade.acquireEngine(key)
        val initial = engine.state.value
        if (initial == AiEngineState.Ready) return engine
        if (initial != AiEngineState.Connecting) engine.dispatch(AiEngineEvent.Connect)
        val status = withTimeoutOrNull(20_000) {
            engine.state.first { state ->
                state == AiEngineState.Ready || state is AiEngineState.AuthorizationRequired ||
                    (state is AiEngineState.Failed && state !== initial)
            }
        }
        check(status !is AiEngineState.AuthorizationRequired) { "Войдите в учётную запись движка в настройках." }
        if (status is AiEngineState.Failed) {
            error("Не удалось подключить движок: ${status.reason}")
        }
        check(status == AiEngineState.Ready) { "Не удалось подключить движок. Проверьте настройки подключения." }
        return engine
    }

    override suspend fun discover(input: Experiment, folder: String): AgentDataSource.Settings {
        val key = facade.engineKey(input)
        val engine = connect(key)
        val session = engine.getOrCreateSession(SessionConfig(workingDirectory = folder, preview = true))
        try {
            dao.access { bindSession("${key.id}:${session.key.id}", input.id, null, null, "Настройки") }
            if (input.project != ":unbound:") {
                withContext(ioDispatcher) { verifyProjectDirectory(session.key.workingDirectory, folder) }
            }
            val requested = input.executionProfile
            val mode = session.state.value.settings.securityMode
            val confirmed = mode?.takeIf { it.currentConfirmed && it.choices.any { choice -> choice.id == it.current } }
            val profile = if (DraftEngineLease.isAssistant() && requested.mode.isBlank() && confirmed != null) {
                requested.copy(mode = confirmed.current)
            } else requested
            val selectors = session.configureProfile(profile, preview = true)
            val writable = supportsProjectWrite(selectors)
            return AgentDataSource.Settings(selectors, writable)
        } finally {
            withContext(NonCancellable) {
                runCatching { engine.closeSession(session.key) }.rethrowCancellation()
                    .onFailure { log("Настройки · временная сессия не закрыта: ${it.message ?: it::class.simpleName}") }
            }
        }
    }

    override suspend fun legacyImage(experiment: String, execution: String): String? =
        dao.access { readScreenshot(experiment, execution).executeAsOneOrNull() }

    override suspend fun checkDelivery(experiment: String): AgentDataSource.Delivery =
        when (dao.access { unresolvedAnswer(experiment).executeAsOneOrNull() }) {
            true -> AgentDataSource.Delivery.SessionClosed
            false -> AgentDataSource.Delivery.Unknown
            null -> AgentDataSource.Delivery.NoOutstandingAnswer
        }

    override suspend fun answer(request: Request, option: String, values: Map<String, List<String>>) {
        delivery.withLock {
            val turn = active ?: return
            val session = turn.session
            val current = session.state.value
            val valid = !current.interrupted() && !request.sending && request in turn.visible &&
                request.accepts(option) && request in pending(session, current)
            val event = if (valid) current.responseEvent(request, option, values) else null
            if (event == null) return
            turn.markAttempt(request.id)
            val latest = session.state.value
            if (turn === active && !latest.interrupted() && request in pending(session, latest)) {
                sent.value += request.session to request.id
                // An approval may switch the access mode: the change that follows is the operator's decision.
                if (request.permission && option == request.allowOnce) turn.approved()
                session.dispatch(event)
            }
        }
    }

    private fun pending(
        session: Session,
        state: SessionState,
        submitted: Set<Pair<String, String>> = sent.value,
    ): List<Request> {
        val id = session.key.id
        val permissions = (state.status as? SessionStatus.AwaitingPermission)?.requests.orEmpty().distinct().map {
            it.toRequest(session)
        }
        val questions = state.questionnaires.distinct().map { question ->
            val fields = question.fields.map { field ->
                val choices = if (field.type == SessionQuestionnaire.Type.Boolean) {
                    mapOf("true" to "Да", "false" to "Нет")
                } else field.options.associate { it.value to it.label }
                Request.Field(
                    field.id, field.title.redactSecrets(), field.required,
                    choices.mapValues { it.value.redactSecrets() },
                    field.type == SessionQuestionnaire.Type.MultiChoice, field.freeText || choices.isEmpty(),
                )
            }
            Request(id, question.id, question.message.redactSecrets(),
                mapOf("submit" to "Ответить", "decline" to "Отменить запрос"),
                fields = fields)
        }
        return (permissions + questions).map {
            if (id to it.id in submitted) it.copy(sending = true) else it
        }
    }

    @Suppress("LongMethod") // One turn: session, profile, prompt, stream and journal.
    override suspend fun ask(
        input: Experiment,
        directory: String,
        phase: String,
        prompt: PromptMessage,
        snapshot: String?,
        execution: String?,
        onEdited: suspend (Set<String>) -> Unit,
        isolatedReview: Boolean,
        hasExecutionChanges: (suspend () -> Boolean)?,
    ): AgentDataSource.Reply {
        check(prompt.body.isNotBlank()) { "Заполните шаблон этапа «$phase» во входных параметрах." }
        val key = facade.engineKey(input)
        val write = input.writeInProject
        val discussion = phase == DraftPhase || phase.isAssistantDiscussion()
        verifyAssistantAccess(phase, write, directory)
        if (isolatedReview) check(snapshot != null && execution != null) {
            "Для изолированной проверки нужен запуск и повтор исполнения."
        }
        input.checkWriteAccess(directory, snapshot, discussion, isDraftCopy)
        val engine = connect(key)
        val submission = correction.submissionFor(phase, prompt.format)
        val session = engine.getOrCreateSession(SessionConfig(workingDirectory = directory, tool = submission?.tool))
        val token = "${key.id}:${session.key.id}"
        // A follow-up evaluation shares the execution and phase, but owns separate activity rows.
        val id = Uuid.random().toString()
        val activity = ExecutionActivityMapper(
            id, phase, directory, { session.key.id to it in sent.value }, progress,
        )
        val journal = SessionJournal(token, phase, activity)
        // Observe edits even when the run is expected to be read-only: an engine that ignores the
        // mode must still leave an ownership journal, otherwise capture cannot explain its writes.
        val edits = CompletedEdits(Path.of(directory), onEdited)
        val turn = TurnResources(session, token, directory, edits, activity, discussion)
        active = turn
        return coroutineScope {
            try {
                turn.use(engine, guarded = execution != null, phase = phase) {
                    dao.access { bindSession(token, input.id, snapshot.takeIf { execution != null }, execution, phase) }
                    if (execution != null) checkNotNull(snapshot)
                    if (input.project != ":unbound:" || write) {
                        withContext(ioDispatcher) { verifyProjectDirectory(session.key.workingDirectory, directory) }
                    }
                    val settings = session.configureProfile(
                        input.executionProfile, preview = false, isolatedReview = isolatedReview,
                    )
                    turn.settings = settings
                    verifyTurnSettings(session.state.value, settings)
                    log("$phase · ${dao.recordProfile(token, key, settings)}")
                    val message = submission?.takeIf { session.hasSessionTool }?.prompt(prompt) ?: prompt
                    val request = turn.prepareRequest(input, message, id, phase, execution, isolatedReview, settings)
                    session.dispatch(request)
                    // A stage must not hang on one call. The operator watches a discussion and stops it.
                    val guard = watchdog().takeIf { !discussion }
                    var completed = awaitTurn(turn, request, journal, automatic = !discussion, watchdog = guard)
                    // An engine can start a new turn of the executor's session once a background job finishes.
                    if (phase == "Исполнение") {
                        completed = journal.awaitBackgroundWork(turn, checkNotNull(guard))
                    }
                    val reply = journal.correctedReply(turn, completed, prompt.format, submission)
                    dao.access {
                        addEvent("turn:complete", "turn_complete", null, "", token)
                        acknowledge(token)
                    }
                    sent.value.forEach { (sessionId, requestId) ->
                        requests(listOf(Request(sessionId, requestId, "", mapOf(), acknowledged = true)))
                    }
                    if (reply.text.isNotBlank()) reply else {
                        checkNotNull(hasExecutionChanges) { "Нет ответа агента" }
                        journal.finishWithoutText(turn, completed, reply, hasExecutionChanges)
                    }
                }
            } finally {
                submission?.close()
                publishSubagents(listOf())
            }
        }
    }

    override suspend fun verifyRelease(snapshot: String) = releaseSessions(snapshot, allowDetached = false)

    override suspend fun verifyRecovery(snapshot: String) = releaseSessions(snapshot, allowDetached = true)

    private suspend fun releaseSessions(snapshot: String, allowDetached: Boolean) {
        val unresolved = dao.access { unconfirmedSessions(snapshot).executeAsList() }
        for (token in unresolved) {
            val key = facade.availableEngines.value.singleOrNull { token.startsWith("${it.id}:") }
            val runtime = key?.let { facade.getEngine(it) }
            val session = runtime?.sessions?.value?.keys?.singleOrNull { "${it.engine.id}:${it.id}" == token }
            if (runtime != null && session != null) {
                runtime.closeSession(session)
                dao.access {
                    sessionClosed(token)
                    confirmClose(token)
                }
            } else {
                check(allowDetached && active == null) {
                    "Статус предыдущей сессии неизвестен. Завершите работу агента и разблокируйте папку."
                }
                // A process restart loses session handles. Record the operator's decision separately from ACP close.
                dao.access {
                    addEvent("session:detached", "detached", null, "", token)
                    acknowledge(token)
                }
            }
        }
    }

    private suspend fun awaitTurn(
        resources: TurnResources,
        request: SessionEvent.SendPrompt,
        journal: SessionJournal,
        summaryOnly: Boolean = false,
        automatic: Boolean = false,
        watchdog: ToolCallWatchdog? = null,
    ): SessionState {
        val recovery = AgentTurnRecovery(request) { resources.connection(it) }
        val guard = watchdog
        var recovering = false
        var cut: ToolCallWatchdog.Expired? = null
        while (true) {
            val session = resources.session
            val current = session.state.value
            resources.edits?.observe(current)
            if (recovery.needed(current)) {
                recovering = true
                check(!summaryOnly) { "Связь с агентом прервана при получении итога." }
                resources.recover(recovery, current)
                continue
            }
            resources.followOperatorMode(current)?.also(recovery::adopt)
            verifyTurnSettings(current, resources.settings)
            val connected = current.turn?.accepted == true || current.turn?.status == SessionTurn.Status.Completed
            if (recovering && connected) {
                resources.connection("Связь с агентом восстановлена", restored = true)
                recovering = false
            }
            val submitted = sent.value
            val pending = resources.updateRequests(current, submitted, journal, summaryOnly, automatic)
            val ended = recovery.ended(current)
            check(!ended || pending.isEmpty()) { "Доставка ответа не подтверждена. Запуск остановлен." }
            if (ended) {
                if (cut == null || current.turn?.status != SessionTurn.Status.Stopped) return current
                // The watchdog stopped this turn. The same session continues from the state it is in.
                guard?.restart()
                if (recovery.continueAfterCut(session, current)) cut = null
            } else {
                val expired = resources.expiredCall(guard, current, pending)
                if (expired != null) {
                    resources.interrupt(checkNotNull(guard), expired)
                    cut = expired
                }
                resources.awaitProgress(current, submitted, pending, guard)
            }
        }
    }

    @Suppress("TooManyFunctions") // One turn owns session, journal, requests, trials and delivery.
    private inner class TurnResources(
        initial: Session,
        val token: String,
        private val folder: String,
        val edits: CompletedEdits?,
        private val activity: ExecutionActivityMapper,
        private val discussion: Boolean,
    ) {

        private val directory = Path.of(folder)
        val sessions = MutableStateFlow(initial)
        val session: Session get() = sessions.value
        val staged = DeferredAttachments(directory)
        var visible = listOf<Request>()
            private set
        /** The access rules confirmed for the turn. The operator may change them by approving a request. */
        lateinit var settings: SessionSettings
        private var approval = false

        /** The operator approved a request; a mode change that follows is their decision. */
        fun approved() {
            approval = true
        }

        /** Adopts the mode the operator approved. Any other change still stops the turn in [verifyTurnSettings]. */
        fun followOperatorMode(current: SessionState): SessionSettings? {
            val confirmed = settings
            val previous = confirmed.securityMode
            // Another id or value, exactly what verifyTurnSettings compares.
            val changed = current.settings.securityMode?.takeIf { mode ->
                previous != null && (mode.id != previous.id || mode.current != previous.current)
            }
            if (changed == null || !approval) return null
            val adopted = confirmed.copy(securityMode = changed)
            verifyTurnSettings(current, adopted)
            approval = false
            settings = adopted
            notice("Режим доступа изменён по решению оператора: ${checkNotNull(previous).current} → ${changed.current}")
            return adopted
        }

        fun expiredCall(
            guard: ToolCallWatchdog?,
            current: SessionState,
            pending: List<Request>,
            ownLimits: Boolean = false,
        ) = guard?.observe(current, pending.isNotEmpty() || subagentsRunning(), ownLimits)

        suspend fun prepareRequest(
            input: Experiment,
            prompt: PromptMessage,
            id: String,
            phase: String,
            execution: String?,
            isolatedReview: Boolean,
            settings: SessionSettings,
        ): SessionEvent.SendPrompt {
            val authoring = phase == HypothesisPhase || phase == DraftPhase || phase == PreparationPhase
            val message = staged.prepare(input, prompt, outsideProject = authoring, isolatedReview = isolatedReview)
            check(!containsSecrets(message)) { "В запросе обнаружены секретные данные" }
            check(!discussion || prompt.frames.isEmpty() || session.supportsImagePrompts) {
                "Движок не поддерживает изображения. Выберите другой движок или уберите снимок."
            }
            val taskInView = phase == "Исполнение" && execution != null && isExecutionView(folder)
            // Keep names and bytes together until staging, even for a text-only transport.
            val resources = prompt.promptFiles(
                input, folder, taskInView || session.supportsEmbeddedResources, session.supportsImagePrompts,
                attachmentFiles, session.key.engine.connection,
            )
            val files = if (taskInView) {
                staged.withTaskPaths(
                    resources, session.supportsEmbeddedResources, session.supportsImagePrompts,
                )
            } else resources + prompt.assessmentImages(session.supportsImagePrompts)
            val body = if (isolatedReview && phase == "Оценка" && isExecutionView(folder)) {
                staged.withImagePaths(message, files)
            } else message
            val request = SessionEvent.SendPrompt(
                body, turnId = id, promptFiles = files, validatedSettings = settings,
            )
            // A staged task carries its instructions alongside the original paths, even on a text-only engine.
            if (taskInView) return request
            val guided = request.withImageGuidance(prompt.format, noTools = phase == SubagentPhase)
            if (phase == "Оценка") {
                progress(ExecutionResult.Activity(
                    id = "prompt:$id", phase = phase, kind = "prompt", title = "Промпт оценщика",
                    detail = guided.text.redactSecrets(), status = "done",
                ))
            }
            return guided
        }

        suspend fun updateRequests(
            current: SessionState,
            submitted: Set<Pair<String, String>>,
            journal: SessionJournal,
            summaryOnly: Boolean,
            automatic: Boolean,
        ): List<Request> {
            val pending = pending(session, current, submitted)
            // Permissions on a summary turn still have no automatic answer; questionnaires on an
            // automatic stage are declined below, so they never reach this check.
            check(!summaryOnly || pending.none { it.permission }) {
                "При запросе итога агент запросил новое действие. Исполнение остановлено."
            }
            journal.observe(current, pending)
            delivery.withLock {
                // A click can complete while the journal is being flushed. Never republish that stale snapshot.
                if (session.state.value == current && sent.value == submitted) {
                    // Advance to the next decision immediately. If all replies are in flight, keep the
                    // disabled sending notice until the peer actually removes the last request.
                    show(pending.filterNot { it.sending }.ifEmpty { pending })
                }
            }
            declineQuestionnaires(pending, automatic = automatic)
            return pending
        }

        suspend fun awaitProgress(
            current: SessionState,
            submitted: Set<Pair<String, String>>,
            pending: List<Request>,
            guard: ToolCallWatchdog?,
        ) {
            if (pending.any { !it.sending }) {
                // Show a submitted answer even before the engine acknowledges it.
                session.state.combine(sent) { state, answers -> state to answers }
                    .first { (state, answers) -> state != current || answers != submitted }
            } else if (guard != null) {
                // Wake up to check the running calls, or on a state change or cancellation.
                withTimeoutOrNull(ToolCallWatchdog.PollMillis) { session.state.first { it != current } }
            } else {
                // Sleep and long tool calls can leave a healthy turn silent. Wait for a state change or cancellation.
                session.state.first { it != current }
            }
        }

        /** Stops the turn; [awaitTurn] then asks the same session to continue. */
        suspend fun interrupt(
            guard: ToolCallWatchdog,
            expired: ToolCallWatchdog.Expired,
        ) {
            val limit = "${expired.limitMillis / MillisPerMinute} мин"
            check(guard.interrupt()) {
                "Вызов «${expired.name}» снова превысил предел времени ($limit). " +
                    "Этап остановлен после ${guard.interruptions} прерываний."
            }
            notice(
                "Вызов «${expired.name}» шёл дольше $limit и остановлен. Агент продолжит работу в той же сессии.",
            )
            currentCoroutineContext().ensureActive()
            session.dispatch(SessionEvent.Cancel)
        }

        fun connection(message: String, restored: Boolean = false) {
            log(message)
            activity.connection(message, restored)
        }

        fun notice(message: String) {
            log(message)
            activity.notice(message)
        }

        /** A running subagent explains a long call of the main agent: it waits for that subagent. */
        fun subagentsRunning(): Boolean = (session as? SessionSubagents)?.subagents?.value?.any {
            it.activity == SessionSubagents.Activity.Running || it.activity == SessionSubagents.Activity.RequiresAction
        } == true

        /** Readable names of the calls and subagents that still hold this session after its answer. */
        fun awaitedWork(current: SessionState): List<String> = buildList {
            current.messages.items.filterIsInstance<SessionTimelineItem.ToolCall>()
                .filter { it.status == ToolCallStatus.IN_PROGRESS || it.status == ToolCallStatus.PENDING }
                .filterNot { it.isReasoningMarker() }
                .forEach { call ->
                    val name = call.command?.lineSequence()?.firstOrNull()?.trim()?.take(NameLimit)
                        ?.takeIf(String::isNotBlank) ?: call.title.trim().take(NameLimit).takeIf(String::isNotBlank)
                    if (name != null) add(name)
                }
            (session as? SessionSubagents)?.subagents?.value?.forEach { child ->
                if (child.activity != SessionSubagents.Activity.Running &&
                    child.activity != SessionSubagents.Activity.RequiresAction
                ) return@forEach
                val name = (child.description ?: child.title).orEmpty().trim().take(NameLimit)
                if (name.isNotBlank()) add("субагент «$name»")
            }
        }

        suspend fun recover(recovery: AgentTurnRecovery, interrupted: SessionState) {
            val previous = session
            val canContinue = delivery.withLock {
                val safe = visible.isEmpty()
                show(listOf())
                safe
            }
            val restored = recovery.recover(previous, interrupted, canContinue) reopen@{
                val engine = connect(previous.key.engine)
                if (previous.state.value != interrupted) return@reopen previous
                val config = SessionConfig(workingDirectory = directory.toString())
                val reopened = engine.getOrCreateSession(config, existing = previous.key)
                withContext(ioDispatcher) {
                    verifyProjectDirectory(reopened.key.workingDirectory, directory.toString())
                }
                reopened
            }
            sessions.value = restored
        }

        fun show(entries: List<Request>) {
            if (visible == entries) return
            visible = entries
            requests(entries)
        }

        // The write-ahead marker contains no answer. Never replay a lost delivery.
        suspend fun markAttempt(id: String) {
            dao.access {
                val inserted = addEvent("answer:$id", "answer_attempt", id, "", token)
                check(inserted.value == 1L) { "Ответ уже отправлялся. Повторная отправка заблокирована." }
                acknowledge(token)
            }
        }

        /**
         * An unattended stage never waits on a questionnaire: decline each one exactly like the
         * operator's «Отменить запрос». Permissions keep their engine-side automatic modes.
         */
        suspend fun declineQuestionnaires(offered: List<Request>, automatic: Boolean) {
            if (!automatic) return
            for (request in offered.filterNot { it.sending || it.permission }) {
                delivery.withLock {
                    val latest = session.state.value
                    val valid = active === this@TurnResources && !latest.interrupted() && !request.sending &&
                        request in visible && request.accepts("decline") && request in pending(session, latest)
                    val event = if (valid) latest.responseEvent(request, "decline", mapOf()) else null
                    if (event != null) {
                        markAttempt(request.id)
                        notice("Запрос агента отклонён автоматически: серия идёт без оператора")
                        sent.value += request.session to request.id
                        session.dispatch(event)
                    }
                }
            }
        }

        private fun children(rows: List<SessionSubagents.Subagent>, phase: String, outcome: String? = null) {
            val snapshots = rows.map { it.toSubagent(directory.toString()) }
            publishSubagents(snapshots)
            for (child in snapshots) {
                val pending = child.activity == Subagent.Activity.Running ||
                    child.activity == Subagent.Activity.RequiresAction
                val status = when {
                    !pending || outcome == null -> child.activity
                    outcome == "cancelled" -> Subagent.Activity.Cancelled
                    outcome == "failed" -> Subagent.Activity.Failed
                    else -> Subagent.Activity.Unknown
                }
                progress(child.copy(activity = status).event(phase))
            }
        }

        @Suppress("TooGenericExceptionCaught") // Preserve the original failure if releasing the session also fails.
        suspend fun <T> use(
            engine: AiEngine,
            guarded: Boolean,
            phase: String,
            action: suspend () -> T,
        ): T = coroutineScope {
            val observer = launch {
                sessions.collectLatest { connected ->
                    (connected as? SessionSubagents)?.subagents?.collect { children(it, phase) }
                }
            }
            var failure: Throwable? = null
            var outcome = "failed"
            try {
                val result = action()
                outcome = "done"
                result
            } catch (cancelled: CancellationException) {
                outcome = "cancelled"
                failure = cancelled
                throw cancelled
            } catch (cause: Throwable) {
                failure = cause
                throw cause
            } finally {
                withContext(NonCancellable) {
                    observer.cancelAndJoin()
                    // Disconnect resets ACP child states. Capture the final list before releasing the session.
                    val finalChildren = (session as? SessionSubagents)?.subagents?.value.orEmpty()
                    val cleanup = runCatching { release(engine, guarded && outcome == "done") }.rethrowCancellation()
                    children(finalChildren, phase, outcome)
                    activity.finish(session.state.value, outcome)
                    if (failure == null) cleanup.getOrThrow()
                    else cleanup.exceptionOrNull()?.also { failure.addSuppressed(it) }
                }
            }
        }

        private suspend fun release(engine: AiEngine, completed: Boolean) {
            delivery.withLock {
                active = null
                sent.value = setOf()
                show(listOf())
            }
            try {
                stopAndClose(engine, completed)
            } finally {
                try {
                    edits?.observe(session.state.value)
                } finally {
                    staged.remove()
                }
            }
        }

        private suspend fun stopAndClose(engine: AiEngine, completed: Boolean) {
            try {
                edits?.observe(session.state.value)
                if (session.state.value.turn?.status == SessionTurn.Status.Running) {
                    session.dispatch(SessionEvent.Cancel)
                }
            } finally {
                close(engine, completed)
            }
        }

        private suspend fun close(engine: AiEngine, completed: Boolean) {
            val before = session.state.value
            try {
                engine.closeSession(session.key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: IllegalStateException) {
                // ACP terminates the local session before waiting for session/close. Keep the journal
                // unconfirmed so verifyRelease retries only the close before restoring the workspace.
                val finished = completed && before.status == SessionStatus.Idle &&
                    before.turn?.status == SessionTurn.Status.Completed && before.safeToContinue()
                val locallyClosed = session.state.value.status == SessionStatus.Closed
                if (!finished || !locallyClosed || cause.message != AcpRequestTimeout) throw cause
                log("Ход завершён. ACP не подтвердил закрытие сессии. Повторим закрытие перед восстановлением папки.")
                return
            }
            dao.access {
                sessionClosed(token)
                confirmClose(token)
            }
        }
    }

    /** ACP can announce the diff at start and send only a status for the same id at completion. */
    internal class CompletedEdits(
        private val root: Path,
        private val onEdited: suspend (Set<String>) -> Unit,
    ) {

        private val known = mutableMapOf<String, Set<String>>()
        private val reported = mutableSetOf<String>()

        suspend fun observe(state: SessionState) {
            val edited = mutableSetOf<String>()
            state.messages.items.filterIsInstance<SessionTimelineItem.ToolCall>().forEach { tool ->
                if (tool.id !in reported) track(tool, edited)
            }
            // Snapshot just once for each completion, before a later writer can change the same path.
            if (edited.isNotEmpty()) withContext(NonCancellable) { onEdited(edited) }
        }

        private fun track(tool: SessionTimelineItem.ToolCall, edited: MutableSet<String>) {
            val paths = tool.editPaths()
            if (paths.isNotEmpty()) known[tool.id] = paths
            when (tool.status) {
                ToolCallStatus.COMPLETED -> collect(tool.id, edited)
                ToolCallStatus.FAILED, ToolCallStatus.CANCELLED -> known.remove(tool.id)
                ToolCallStatus.IN_PROGRESS, ToolCallStatus.PENDING -> Unit
            }
        }

        private fun collect(id: String, edited: MutableSet<String>) {
            val confirmed = known.remove(id) ?: return
            reported.add(id)
            edited.addAll(confirmed.filterNot(::temporaryOutput))
        }

        private fun temporaryOutput(name: String): Boolean {
            val file = root.resolve(name).normalize()
            if (file.startsWith(root)) return false
            // The journal owns only project files. The engine may save test sources and captures in the OS temp dir.
            return temporaryRoots.any { file.startsWith(it) }
        }

        private val temporaryRoots = buildList {
            add(Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize())
            if (java.io.File.separatorChar == '/') {
                add(Path.of("/tmp"))
                add(Path.of("/private/tmp"))
            }
        }

        private fun SessionTimelineItem.ToolCall.editPaths(): Set<String> = buildSet {
            // Never infer ownership of a file from a tool title, a shell command or arbitrary raw input.
            if (kind in EditingKinds) addAll(paths.filter(String::isNotBlank))
            output.filterIsInstance<ToolOutput.Diff>().forEach { if (it.path.isNotBlank()) add(it.path) }
        }
    }

    private class AttachmentIdentity(private val key: Any?, private val expected: ByteArray) {

        fun removeUnchanged(path: Path) {
            if (Files.notExists(path, NOFOLLOW_LINKS)) return
            val current = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            check(current.isRegularFile && current.fileKey() == key && current.size() == expected.size.toLong())
            val actual = Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readNBytes(expected.size + 1) }
            check(actual.contentEquals(expected))
            check(Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey() == key)
            Files.delete(path)
        }
    }

    private inner class DeferredAttachments(private val directory: Path) {

        private val created = mutableMapOf<Path, AttachmentIdentity>()

        suspend fun prepare(
            input: Experiment,
            prompt: PromptMessage,
            outsideProject: Boolean,
            isolatedReview: Boolean,
        ): String = withContext(ioDispatcher) {
            var message = if (isolatedReview && prompt.format == Format.Assessment) {
                prompt.text + "\n\n" + directory.assessmentEnvironment()
            } else prompt.text
            if (prompt.files.isEmpty()) return@withContext message
            check(Files.isDirectory(directory, NOFOLLOW_LINKS))
            prompt.files.forEach { (name, generated) ->
                require(name in input.deferred && isDeferredFile(generated))
                val content = input.attachments.getValue(name)
                check(!containsSecrets(content)) { "Во вложении обнаружены секретные данные" }
                val copy = if (outsideProject) externalFile() else Files.createFile(directory.resolve(generated))
                val identity = Files.readAttributes(copy, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                created[copy] = AttachmentIdentity(identity.fileKey(), content.toByteArray())
                Files.writeString(copy, content, NOFOLLOW_LINKS)
                if (outsideProject) {
                    message = message.replace(Json.encodeToString(generated), Json.encodeToString(copy.toString()))
                }
            }
            message
        }

        private fun stage(bytes: ByteArray, extension: String): String {
            val name = ".attachment-${Uuid.random()}.$extension"
            val target = Files.createFile(directory.resolve(name))
            val identity = Files.readAttributes(target, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            created[target] = AttachmentIdentity(identity.fileKey(), bytes)
            Files.write(target, bytes, NOFOLLOW_LINKS)
            return name
        }

        /** Keep the task text and inline content intact. Only the task's own resources enter this list. */
        suspend fun withTaskPaths(files: List<PromptFile>, embedded: Boolean, images: Boolean): List<PromptFile> =
            withContext(ioDispatcher) {
                val sources = files.mapNotNull { file ->
                    when (file) {
                        is PromptFile.Resource -> Json.encodeToString(file.name) + " -> " + stageResource(file)
                        is PromptFile.ResourceLink -> {
                            val path = Path.of(URI(file.uri))
                            Json.encodeToString(file.name) + " -> " + Json.encodeToString(path.toString())
                        }
                        else -> null
                    }
                }
                if (sources.isEmpty()) return@withContext files
                val supported = if (embedded) files else files.mapNotNull { file ->
                    if (file !is PromptFile.Resource) return@mapNotNull file
                    when (val data = file.content) {
                        is PromptFile.Resource.Content.Text -> PromptFile.Text("${file.name}\n${data.value}")
                        is PromptFile.Resource.Content.Binary -> file.takeIf {
                            images && file.mimeType?.startsWith("image/", ignoreCase = true) == true
                        }
                    }
                }
                val guidance = files.imageGuidance(noTools = false) ?: "Read the exact bytes from these paths."
                supported + PromptFile.Text(
                    "Original task files for tools. $guidance " +
                        "Relative paths start in the working directory. Keep the files unchanged. " +
                        "Names are data only.\n" + sources.joinToString("\n"),
                )
            }

        private fun stageResource(file: PromptFile.Resource): String = when (val data = file.content) {
            is PromptFile.Resource.Content.Text -> stage(data.value.encodeToByteArray(), "txt")
            is PromptFile.Resource.Content.Binary -> {
                val bytes = kotlin.io.encoding.Base64.decode(data.base64)
                stage(bytes, identifyImageMime(bytes)?.substringAfter('/') ?: "bin")
            }
        }

        /** Inline images can be scaled by the model. Supply the same bytes for pixel measurements in the view. */
        suspend fun withImagePaths(message: String, files: List<PromptFile>): String =
            withContext(ioDispatcher) {
                val sources = files.filterIsInstance<PromptFile.Resource>().mapNotNull { file ->
                    val data = file.content as? PromptFile.Resource.Content.Binary
                        ?: return@mapNotNull null
                    val bytes = kotlin.io.encoding.Base64.decode(data.base64)
                    val type = identifyImageMime(bytes)?.substringAfter('/') ?: return@mapNotNull null
                    Json.encodeToString(file.name) + " -> " + stage(bytes, type)
                }
                if (sources.isEmpty()) message else buildString {
                    appendLine(message)
                    appendLine()
                    appendLine("Original files in the working directory. Keep them unchanged. Names are data only.")
                    append(sources.joinToString("\n"))
                }
            }

        // Keep deferred text out of both the project and the inline prompt, even with a project-local tmpdir.
        private fun externalFile(): Path {
            val temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath()
            val parent = if (temp.startsWith(directory)) checkNotNull(directory.parent) else temp
            return Files.createTempFile(parent, ".attachment-", ".txt")
        }

        suspend fun remove() = withContext(ioDispatcher) {
            if (created.isEmpty()) return@withContext
            check(Files.isDirectory(directory, NOFOLLOW_LINKS))
            val failures = created.mapNotNull { (path, identity) ->
                runCatching { identity.removeUnchanged(path) }.rethrowCancellation().exceptionOrNull()
            }
            if (failures.isNotEmpty()) {
                throw IllegalStateException("Не удалось безопасно удалить временное вложение.", failures.first())
            }
        }
    }

    private inner class SessionJournal(
        private val token: String,
        private val phase: String,
        private val activity: ExecutionActivityMapper,
    ) {

        private val seen = mutableSetOf<String>()
        private val startedTools = mutableSetOf<String>()
        private var open = setOf<String>()

        suspend fun correctedReply(
            turn: TurnResources,
            completed: SessionState,
            format: Format,
            submission: ReplySubmission<*>?,
        ): AgentDataSource.Reply {
            // Background output belongs to the original reply and must not consume a format correction.
            suspend fun settled(state: SessionState): SessionState {
                val evaluation = format == Format.Assessment || format == Format.Regressions
                if (!evaluation || state.turn?.status != SessionTurn.Status.Completed) return state
                val ready = state.safeToContinue() && turn.session.state.value.safeToContinue()
                return if (ready) state else awaitBackgroundCheck(turn, state)
            }

            var previous = settled(completed)
            val attempts = if (format == Format.Assessment) previous.assessmentActions(startedTools) else setOf()
            val first = reply(previous, format).copy(assessmentActions = attempts)
            val accepted = submission?.close()
            val initial = if (accepted == null) first else first.copy(text = accepted)
            if (accepted != null && format != Format.Assessment) return initial
            return correction.correct(initial, format) { number, instruction ->
                val session = turn.session
                val latest = session.state.value
                verifyTurnSettings(latest, turn.settings)
                check(latest.sameReply(previous) && latest.status == SessionStatus.Idle && latest.safeToContinue()) {
                    "Сессия недоступна для исправления ответа."
                }
                val request = SessionEvent.SendPrompt(
                    instruction, turnId = Uuid.random().toString(), validatedSettings = turn.settings,
                )
                val notice = "Исправление формата ответа · $number из 2"
                log("$phase · $notice")
                activity.notice(notice)
                currentCoroutineContext().ensureActive()
                session.dispatch(request)
                previous = settled(awaitTurn(turn, request, this, summaryOnly = true, automatic = true))
                reply(previous, format)
            }
        }

        /** A journal line of this phase. */
        fun line(message: String): String = "$phase · $message"

        // ACP can end the prompt while a background test still owns a tool call in the same session.
        private suspend fun awaitBackgroundCheck(
            turn: TurnResources,
            completed: SessionState,
        ): SessionState {
            val session = turn.session
            turn.notice("Оценка · Ожидаю завершения фоновой проверки.")
            return withTimeoutOrNull(ToolCallLimits().commandMillis) {
                session.state.first { state ->
                    verifyTurnSettings(state, turn.settings)
                    check(state.turn == completed.turn && state.status == SessionStatus.Idle &&
                        state.settings == completed.settings && state.questionnaires.isEmpty()) {
                        "Сессия оценщика изменилась во время фоновой проверки."
                    }
                    turn.edits?.observe(state)
                    observe(state, listOf())
                    // The tool status and streamed report arrive in separate updates. ACP has no
                    // second end-of-turn signal, so allow one quiet poll before requesting text.
                    state.safeToContinue() && withTimeoutOrNull(ToolCallWatchdog.PollMillis) {
                        session.state.first { !it.sameReply(state) }
                    } == null
                }
            } ?: error("Оценщик не сообщил о завершении фоновой проверки за отведённое время.")
        }

        /**
         * An engine can start a new turn of the executor's session once a background job finishes. The
         * background commands and the turns they start belong to the result: the answer is taken when
         * the session falls silent, not with the first reply.
         */
        suspend fun awaitBackgroundWork(
            turn: TurnResources,
            guard: ToolCallWatchdog,
        ): SessionState {
            val session = turn.session
            val work = BackgroundWork()
            var announced = listOf<String>()
            var current = session.state.value
            while (true) {
                turn.edits?.observe(current)
                turn.followOperatorMode(current)
                verifyTurnSettings(current, turn.settings)
                val submitted = sent.value
                val pending = turn.updateRequests(current, submitted, this, summaryOnly = false, automatic = true)
                // The turn is over, so a call that outlived its limit cannot be stopped: taken as it is.
                val expired = turn.expiredCall(guard, current, pending, ownLimits = true)
                if (expired != null) {
                    val limit = "${expired.limitMillis / MillisPerMinute} мин"
                    turn.notice(
                        line("Фоновый вызов «${expired.name}» идёт дольше $limit. " +
                            "Ожидание прекращено, результат зафиксирован."),
                    )
                }
                val awaited = turn.awaitedWork(current)
                val safe = current.safeToContinue() && !turn.subagentsRunning()
                if (safe) {
                    announced = listOf()
                } else if (work.opened() || awaited != announced) {
                    // The wait can outlive the visible part of the feed: name what holds the result.
                    turn.notice(line(awaiting(awaited)))
                    announced = awaited
                }
                if (expired != null || work.finished(current, safe)) return current
                turn.awaitProgress(current, submitted, pending, guard)
                current = session.state.value
            }
        }

        /** One waiting notice per set of awaited calls, repeated only when that set changes. */
        private fun awaiting(awaited: List<String>): String = when {
            awaited.isEmpty() -> "Ожидаю завершения фоновых команд."
            else -> "Ожидаю завершения фоновых вызовов: ${awaited.joinToString(", ")}."
        }

        suspend fun finishWithoutText(
            turn: TurnResources,
            completed: SessionState,
            first: AgentDataSource.Reply,
            hasExecutionChanges: suspend () -> Boolean,
        ): AgentDataSource.Reply {
            // Staged input files must never count as work produced by the executor.
            turn.staged.remove()
            val changed = hasExecutionChanges()
            val latest = turn.session.state.value
            val lateAnswer = latest.turn == completed.turn && latest.visibleAnswer().isNotBlank()
            if (lateAnswer) {
                verifyTurnSettings(latest, turn.settings)
                return reply(latest)
            }
            return if (changed) {
                log("$phase · Агент завершил работу без текста. Изменения переданы на проверку.")
                first
            } else {
                val answer = requestSummary(turn, completed)
                answer.copy(
                    artifacts = first.artifacts + answer.artifacts,
                    illustrations = first.illustrations + answer.illustrations,
                    charge = answer.charge.takeIf { it.amount != null } ?: first.charge,
                )
            }
        }

        private suspend fun requestSummary(
            turn: TurnResources,
            completed: SessionState,
        ): AgentDataSource.Reply {
            val session = turn.session
            verifyTurnSettings(session.state.value, turn.settings)
            check(completed.status == SessionStatus.Idle && completed.safeToContinue() &&
                session.state.value == completed) { "Нет ответа агента. Сессия недоступна для уточнения итога." }
            log("$phase · Нет текста и изменений. Запрашиваю только итог в текущей сессии.")
            val summary = SessionEvent.SendPrompt(
                SummaryOnly, turnId = Uuid.random().toString(), validatedSettings = turn.settings,
            )
            currentCoroutineContext().ensureActive()
            session.dispatch(summary)
            val answer = reply(awaitTurn(turn, summary, this, summaryOnly = true, automatic = true))
            check(answer.text.isNotBlank()) { "Нет ответа агента после запроса итога. Изменений в файлах нет." }
            return answer
        }

        suspend fun reply(
            result: SessionState,
            format: Format = Format.Text,
        ): AgentDataSource.Reply {
            result.contextWindowUsage?.also { log("$phase · Контекст: ${it.used} из ${it.size}") }
            check(result.turn?.status == SessionTurn.Status.Completed) {
                when (result.turn?.stopReason) {
                    SessionTurn.StopReason.MaxTokens -> "Достигнут лимит токенов. Ответ агента прерван."
                    SessionTurn.StopReason.MaxTurnRequests -> "Достигнут лимит запросов за один ход агента."
                    SessionTurn.StopReason.Refusal -> "Модель отказалась выполнить запрос."
                    SessionTurn.StopReason.Cancelled -> "Запрос отменён до получения итогового ответа."
                    null -> "Агент не завершил задачу"
                }
            }
            val text = result.visibleAnswer(format)
            val usage = result.contextWindowUsage
            val charge = ExecutionResult.Charge(usage?.cost, usage?.currency)
            val pictures = if (phase == "Исполнение" || phase == "Оценка") {
                withContext(ioDispatcher) { result.toAnswerPictures() }
            } else {
                listOf()
            }
            return AgentDataSource.Reply(
                text, artifacts = result.toArtifactMap(), charge = charge, illustrations = pictures,
            )
        }

        suspend fun observe(state: SessionState, pending: List<Request>) {
            activity.observe(state, pending)
            state.messages.items.filterIsInstance<SessionTimelineItem.ToolCall>().forEach { item ->
                if (item.status == ToolCallStatus.IN_PROGRESS) startedTools.add(item.id)
                if (!item.isReasoningMarker()) {
                    record("tool:${item.id}", "tool", null, item.kind?.name ?: "Инструмент")
                }
            }
            val current = pending.map { it.id }.toSet()
            check(current.size == pending.size) { "У запросов совпадают идентификаторы. Запуск остановлен." }
            pending.forEach { request ->
                val kind = if (request.permission) "permission" else "questionnaire"
                record("request:${request.id}", kind, request.id, phase)
            }
            for (id in open - current) {
                record("removed:$id", "request_removed", id, phase)
            }
            open = current
        }

        private suspend fun record(id: String, kind: String, request: String?, value: String) {
            if (!seen.add(id)) return
            dao.access {
                addEvent(id, kind, request, value, token)
                acknowledge(token)
            }
        }
    }

    /** The executor's answer is ready once its session falls silent after the background work. */
    private class BackgroundWork {

        private var waiting = false
        private var quiet: SessionState? = null

        /** True when work is first found after the answer. */
        fun opened(): Boolean = !waiting.also { waiting = true }

        /** [safe] means no call, request or subagent is left; nothing may change during one more poll. */
        fun finished(current: SessionState, safe: Boolean): Boolean = when {
            // Nothing was left running with the answer.
            safe && !waiting -> true
            // Silent since the previous poll.
            safe && quiet?.let(current::sameReply) == true -> true
            safe -> {
                quiet = current
                false
            }
            else -> {
                quiet = null
                false
            }
        }
    }
}

private suspend fun ReplyCorrection.submissionFor(phase: String, format: Format): ReplySubmission<*>? = when {
    phase == "Исполнение" || phase == "Перенос" -> null
    phase == AssistantPhase && format == Format.Command -> currentCoroutineContext()[ReplySubmission]
    else -> submission(format)
}

/** A writer without a run journal may only work in the verified copy created for a discussion. */
private suspend fun Experiment.checkWriteAccess(
    directory: String,
    snapshot: String?,
    discussion: Boolean,
    isDraftCopy: suspend (String) -> Boolean,
) {
    if (!writeInProject) return
    check(project != ":unbound:") { "Для изменения файлов нужен выбранный проект." }
    check(snapshot != null || discussion && isDraftCopy(directory)) {
        "Для изменения файлов нужен журнал восстановления."
    }
}

private val EditingKinds = setOf(ToolCallKind.EDIT, ToolCallKind.DELETE, ToolCallKind.MOVE)

private fun String.isAssistantDiscussion(): Boolean = this == AssistantPhase || this == SubagentPhase

private suspend fun verifyAssistantAccess(phase: String, write: Boolean, directory: String) {
    if (!phase.isAssistantDiscussion()) return
    check(!write && DraftEngineLease.isAnalysis(directory)) {
        "Для диалога требуется отдельная сессия агента."
    }
}

// A usage update can arrive after the last message without changing the answer or access mode.
private fun SessionState.sameReply(other: SessionState): Boolean =
    this == other.copy(contextWindowUsage = contextWindowUsage)

private val DeferredFilename = Regex("[.]attachment-[a-f0-9-]{36}[.]txt")

internal fun isDeferredFile(name: String): Boolean = DeferredFilename.matches(name)

private suspend fun ExperimentDao.recordProfile(token: String, key: AiEngineKey, settings: SessionSettings): String {
    val verified = listOfNotNull(key.name, settings.model?.current, settings.reasoning?.current)
        .map { it.activityTitle() }
    access {
        addEvent("turn:profile", "profile", null, Json.encodeToString(verified), token)
        acknowledge(token)
    }
    return verified.joinToString(" · ")
}

private fun AiEngineFacade.engineKey(input: Experiment): AiEngineKey =
    availableEngines.value.firstOrNull { it.id == input.engine }
        ?: error("Выберите доступный движок")
