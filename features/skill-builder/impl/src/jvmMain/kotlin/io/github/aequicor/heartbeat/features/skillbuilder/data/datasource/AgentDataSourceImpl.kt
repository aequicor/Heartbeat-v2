package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSubagents
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.ExecutionActivityMapper
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.activityTitle
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.isReasoningMarker
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.toSubagent
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DraftEngineLease
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.evidence.CompilationEvidence
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toArtifactMap
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.answerPictures
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.PromptAttachmentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest as Request
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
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
    private val requests: (List<Request>) -> Unit,
    private val log: (String) -> Unit,
    private val progress: (ExecutionResult.Activity) -> Unit,
    private val publishSubagents: (List<Subagent>) -> Unit,
    private val ioDispatcher: CoroutineDispatcher,
    private val isDraftCopy: suspend (String) -> Boolean = { false },
    private val attachmentFiles: PromptAttachmentDataSource? = null,
) : AgentDataSource {

    @Volatile
    private var active: TurnResources? = null
    private val delivery = Mutex()
    private val sent = MutableStateFlow<Set<Pair<String, String>>>(setOf())

    private companion object {
        const val InactivityMillis = 5 * 60 * 1000L
        const val SummaryOnly = "Return only a brief summary in the user's language. " +
            "Do not repeat the task, call tools or modify files. " +
            "If there is no result, explain why."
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
        val key = facade.availableEngines.value.firstOrNull { it.id == input.engine }
            ?: error("Выберите доступный движок")
        val engine = connect(key)
        val session = engine.getOrCreateSession(SessionConfig(workingDirectory = folder, preview = true))
        try {
            dao.access { bindSession("${key.id}:${session.key.id}", input.id, null, null, "Настройки") }
            if (input.project != ":unbound:") {
                withContext(ioDispatcher) { verifyProjectDirectory(session.key.workingDirectory, folder) }
            }
            val selectors = session.configureProfile(input.executionProfile, preview = true)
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
        val key = facade.availableEngines.value.firstOrNull { it.id == input.engine }
            ?: error("Выберите доступный движок")
        val write = input.writeInProject
        val discussion = phase == DraftPhase || phase == AssistantPhase
        if (phase == AssistantPhase) {
            check(!write && DraftEngineLease.isAnalysis(directory)) {
                "Для диалога требуется отдельная сессия без терминала."
            }
        }
        if (isolatedReview) check(snapshot != null && execution != null) {
            "Для изолированной проверки нужен запуск и повтор исполнения."
        }
        input.checkWriteAccess(directory, snapshot, discussion, isDraftCopy)
        val engine = connect(key)
        val session = engine.getOrCreateSession(SessionConfig(workingDirectory = directory))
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
        val turn = TurnResources(session, token, Path.of(directory), edits, activity)
        active = turn
        return coroutineScope {
            val subagentJob = launch {
                turn.sessions.collectLatest { connected ->
                    publishSubagents(listOf())
                    (connected as? SessionSubagents)?.subagents?.collect { list ->
                        publishSubagents(list.map { child -> child.toSubagent(directory) })
                    }
                }
            }
            try {
                turn.use(engine) {
                    dao.access { bindSession(token, input.id, snapshot.takeIf { execution != null }, execution, phase) }
                    if (execution != null) checkNotNull(snapshot)
                    if (input.project != ":unbound:" || write) {
                        withContext(ioDispatcher) { verifyProjectDirectory(session.key.workingDirectory, directory) }
                    }
                    val settings = session.configureProfile(
                        input.executionProfile, preview = false, isolatedReview = isolatedReview,
                    )
                    verifyTurnSettings(session.state.value, settings)
                    log("$phase · ${dao.recordProfile(token, key, settings)}")
                    val message = prompt.text
                    check(!containsSecrets(message)) { "В запросе обнаружены секретные данные" }
                    if (phase == "Оценка") {
                        progress(ExecutionResult.Activity(
                            id = "prompt:$id", phase = phase, kind = "prompt", title = "Промпт оценщика",
                            detail = message.redactSecrets(), status = "done",
                        ))
                    }
                    turn.staged.prepare(input, prompt.files)
                    check(!discussion || prompt.frames.isEmpty() || session.supportsImagePrompts) {
                        "Движок не поддерживает изображения. Выберите другой движок или уберите снимок."
                    }
                    val files = prompt.promptFiles(
                        input, directory, session.supportsEmbeddedResources, session.supportsImagePrompts,
                        attachmentFiles,
                    ) +
                        prompt.assessmentImages(session.supportsImagePrompts)
                    val request = SessionEvent.SendPrompt(
                        message, turnId = id, promptFiles = files, validatedSettings = settings,
                    )
                    session.dispatch(request)
                    val completed = awaitTurn(turn, request, journal)
                    val reply = journal.reply(completed)
                    dao.access {
                        addEvent("turn:complete", "turn_complete", null, "", token)
                        acknowledge(token)
                    }
                    sent.value.forEach { (sessionId, requestId) ->
                        requests(listOf(Request(sessionId, requestId, "", mapOf(), acknowledged = true)))
                    }
                    if (reply.text.isNotBlank()) reply else {
                        checkNotNull(hasExecutionChanges) { "Нет ответа агента" }
                        journal.finishWithoutText(turn, completed, reply, settings, hasExecutionChanges)
                    }
                }
            } finally {
                subagentJob.cancel()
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
    ): SessionState {
        val settings = checkNotNull(request.validatedSettings)
        val recovery = AgentTurnRecovery(request) { resources.connection(it) }
        var recovering = false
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
            verifyTurnSettings(current, settings)
            if (recovering) {
                resources.connection("Связь с агентом восстановлена", restored = true)
                recovering = false
            }
            val submitted = sent.value
            val pending = pending(session, current, submitted)
            check(!summaryOnly || pending.isEmpty()) {
                "При запросе итога агент запросил новое действие. Исполнение остановлено."
            }
            journal.observe(current, pending)
            delivery.withLock {
                // A click can complete while the journal is being flushed. Never republish that stale snapshot.
                if (session.state.value == current && sent.value == submitted) {
                    // Advance to the next decision immediately. If all replies are in flight, keep the
                    // disabled sending notice until the peer actually removes the last request.
                    resources.show(pending.filterNot { it.sending }.ifEmpty { pending })
                }
            }
            val ended = recovery.ended(current)
            check(!ended || pending.isEmpty()) { "Доставка ответа не подтверждена. Запуск остановлен." }
            if (ended) return current
            if (pending.any { !it.sending }) {
                // User think time is not engine inactivity. Resume the engine timeout even if dispatch
                // returns before the ACP peer publishes a new state.
                session.state.combine(sent) { state, answers -> state to answers }
                    .first { (state, answers) -> state != current || answers != submitted }
            } else {
                withTimeoutOrNull(InactivityMillis) { session.state.first { it != current } }
                    ?: error("Агент не отвечает: нет событий 5 минут. Проверьте сессию.")
            }
        }
    }

    private inner class TurnResources(
        initial: Session,
        val token: String,
        private val directory: Path,
        val edits: CompletedEdits?,
        private val activity: ExecutionActivityMapper,
    ) {

        val sessions = MutableStateFlow(initial)
        val session: Session get() = sessions.value
        val staged = DeferredAttachments(directory)
        var visible = listOf<Request>()
            private set

        fun connection(message: String, restored: Boolean = false) {
            log(message)
            activity.connection(message, restored)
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

        suspend fun <T> use(engine: AiEngine, action: suspend () -> T): T {
            var cancellation: CancellationException? = null
            var outcome = "failed"
            try {
                val result = action()
                outcome = "done"
                return result
            } catch (cancelled: CancellationException) {
                outcome = "cancelled"
                cancellation = cancelled
                throw cancelled
            } finally {
                withContext(NonCancellable) {
                    val cleanup = runCatching { release(engine) }.rethrowCancellation()
                    activity.finish(session.state.value, outcome)
                    if (cancellation == null) cleanup.getOrThrow()
                    else cleanup.exceptionOrNull()?.also { cancellation.addSuppressed(it) }
                }
            }
        }

        private suspend fun release(engine: AiEngine) {
            delivery.withLock {
                active = null
                sent.value = setOf()
                show(listOf())
            }
            try {
                stopAndClose(engine)
            } finally {
                try {
                    edits?.observe(session.state.value)
                } finally {
                    staged.remove()
                }
            }
        }

        private suspend fun stopAndClose(engine: AiEngine) {
            try {
                edits?.observe(session.state.value)
                if (session.state.value.turn?.status == SessionTurn.Status.Running) {
                    session.dispatch(SessionEvent.Cancel)
                }
            } finally {
                engine.closeSession(session.key)
                dao.access {
                    sessionClosed(token)
                    confirmClose(token)
                }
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

        suspend fun prepare(input: Experiment, files: Map<String, String>): Unit = withContext(ioDispatcher) {
            if (files.isEmpty()) return@withContext
            check(Files.isDirectory(directory, NOFOLLOW_LINKS))
            files.forEach { (name, generated) ->
                require(name in input.deferred && DeferredFilename.matches(generated))
                val content = input.attachments.getValue(name)
                check(!containsSecrets(content)) { "Во вложении обнаружены секретные данные" }
                val copy = Files.createFile(directory.resolve(generated))
                val identity = Files.readAttributes(copy, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                created[copy] = AttachmentIdentity(identity.fileKey(), content.toByteArray())
                Files.writeString(copy, content, NOFOLLOW_LINKS)
            }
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
        private var open = setOf<String>()
        private val compilation = CompilationEvidence()

        suspend fun finishWithoutText(
            turn: TurnResources,
            completed: SessionState,
            first: AgentDataSource.Reply,
            settings: SessionSettings,
            hasExecutionChanges: suspend () -> Boolean,
        ): AgentDataSource.Reply {
            // Staged input files must never count as work produced by the executor.
            turn.staged.remove()
            val changed = hasExecutionChanges()
            val latest = turn.session.state.value
            val lateAnswer = latest.turn == completed.turn && latest.visibleAnswer().isNotBlank()
            if (lateAnswer) {
                verifyTurnSettings(latest, settings)
                return reply(latest)
            }
            return if (changed) {
                log("$phase · Агент завершил работу без текста. Изменения переданы на проверку.")
                first
            } else {
                val answer = requestSummary(turn, completed, settings)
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
            settings: SessionSettings,
        ): AgentDataSource.Reply {
            val session = turn.session
            verifyTurnSettings(session.state.value, settings)
            check(completed.status == SessionStatus.Idle && completed.safeToContinue() &&
                session.state.value == completed) { "Нет ответа агента. Сессия недоступна для уточнения итога." }
            log("$phase · Нет текста и изменений. Запрашиваю только итог в текущей сессии.")
            val summary = SessionEvent.SendPrompt(
                SummaryOnly, turnId = Uuid.random().toString(), validatedSettings = settings,
            )
            currentCoroutineContext().ensureActive()
            session.dispatch(summary)
            val answer = reply(awaitTurn(turn, summary, this, summaryOnly = true))
            check(answer.text.isNotBlank()) { "Нет ответа агента после запроса итога. Изменений в файлах нет." }
            return answer
        }

        suspend fun reply(result: SessionState): AgentDataSource.Reply {
            result.contextWindowUsage?.also { log("$phase · Контекст: ${it.used} из ${it.size}") }
            check(result.turn?.status == SessionTurn.Status.Completed) { "Агент не завершил задачу" }
            val text = result.visibleAnswer()
            val compiled = when (compilation.verdict) {
                CompilationEvidence.Verdict.Passed -> true
                CompilationEvidence.Verdict.Failed -> false
                CompilationEvidence.Verdict.Unknown -> null
            }
            val usage = result.contextWindowUsage
            val charge = ExecutionResult.Charge(usage?.cost, usage?.currency)
            val pictures = if (phase == "Исполнение" || phase == "Оценка") {
                withContext(ioDispatcher) { result.answerPictures() }
            } else {
                emptyList()
            }
            return AgentDataSource.Reply(
                text, compiled, compilation.diagnostic, result.toArtifactMap(), charge, pictures,
            )
        }

        suspend fun observe(state: SessionState, pending: List<Request>) {
            activity.observe(state, pending)
            compilation.observe(state)
            state.messages.items.filterIsInstance<SessionTimelineItem.ToolCall>().forEach { item ->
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

/** Ignore empty trailing chunks, reasoning and replies belonging to a previous prompt. */
private fun SessionState.visibleAnswer(): String =
    messages.items.asReversed().asSequence()
        .takeWhile { it !is SessionTimelineItem.UserMessage }
        .filterIsInstance<SessionTimelineItem.AgentMessage>()
        .filterNot { it.reasoning }
        .map { message -> message.content.filterIsInstance<SessionContent.Text>().joinToString("") { it.text } }
        .firstOrNull { it.isNotBlank() }.orEmpty().redactSecrets()

private fun SessionState.permission(id: String) =
    (status as? SessionStatus.AwaitingPermission)?.requests?.distinct()?.singleOrNull { it.requestId == id }

private fun SessionState.responseEvent(
    request: Request,
    option: String,
    values: Map<String, List<String>>,
): SessionEvent? {
    val permission = permission(request.id)
    return if (permission != null) {
        when {
            option == request.allowOnce && permission.options.any { it.id == option && it.kind == "allow_once" } ->
                SessionEvent.AnswerPermission(request.id, option)
            option == "cancel" -> SessionEvent.CancelPermission(request.id)
            permission.options.any { it.id == option && it.kind == "reject_once" } ->
                SessionEvent.AnswerPermission(request.id, option)
            else -> null
        }
    } else {
        questionnaires.firstOrNull { it.id == request.id }?.let { question ->
            SessionEvent.AnswerQuestionnaire(question.id, question.answer(option, values))
        }
    }
}

private fun SessionQuestionnaire.answer(option: String, values: Map<String, List<String>>): QuestionnaireAnswer =
    if (option == "decline") QuestionnaireAnswer.Decline else {
        val answers = mutableMapOf<String, QuestionnaireAnswer.Value>()
        for (field in fields) {
            val selected = values[field.id].orEmpty().filter { it.isNotBlank() }
            if (selected.isNotEmpty() || field.required) {
                answers[field.id] = checkNotNull(field.toAnswer(selected)) {
                    "Проверьте ответ на вопрос «${field.title}»"
                }
            }
        }
        QuestionnaireAnswer.Accept(answers)
    }

private fun SessionQuestionnaire.Field.toAnswer(values: List<String>): QuestionnaireAnswer.Value? {
    val text = values.singleOrNull()
    return when (type) {
        SessionQuestionnaire.Type.Text -> text?.takeIf {
            it.length in (minLength ?: 0)..(maxLength ?: Int.MAX_VALUE)
        }?.let(QuestionnaireAnswer.Value::Text)
        SessionQuestionnaire.Type.Choice -> text?.takeIf { freeText || accepts(it) }
            ?.let(QuestionnaireAnswer.Value::Text)
        SessionQuestionnaire.Type.MultiChoice -> multiple(values)
        SessionQuestionnaire.Type.Boolean -> text?.toBooleanStrictOrNull()?.let(QuestionnaireAnswer.Value::Flag)
        SessionQuestionnaire.Type.Integer -> integer(text)
        SessionQuestionnaire.Type.Number -> number(text)
    }
}

private fun SessionQuestionnaire.Field.accepts(value: String): Boolean = options.any { it.value == value }

private fun SessionQuestionnaire.Field.multiple(values: List<String>): QuestionnaireAnswer.Value? = values.takeIf {
    it.size.toLong() in (minItems ?: 1L)..(maxItems ?: Long.MAX_VALUE) && it.all { value -> freeText || accepts(value) }
}?.let(QuestionnaireAnswer.Value::Choices)

private fun SessionQuestionnaire.Field.integer(text: String?): QuestionnaireAnswer.Value? =
    text?.trim()?.toLongOrNull()?.takeIf {
        it in (minInteger ?: Long.MIN_VALUE)..(maxInteger ?: Long.MAX_VALUE)
    }?.let(QuestionnaireAnswer.Value::Integer)

private fun SessionQuestionnaire.Field.number(text: String?): QuestionnaireAnswer.Value? =
    text?.trim()?.toDoubleOrNull()?.takeIf {
        it.isFinite() && it in (minNumber ?: -Double.MAX_VALUE)..(maxNumber ?: Double.MAX_VALUE)
    }?.let(QuestionnaireAnswer.Value::Number)

private val EditingKinds = setOf(ToolCallKind.EDIT, ToolCallKind.DELETE, ToolCallKind.MOVE)

internal val DeferredFilename = Regex("[.]attachment-[a-f0-9-]{36}[.]txt")

private suspend fun ExperimentDao.recordProfile(token: String, key: AiEngineKey, settings: SessionSettings): String {
    val verified = listOfNotNull(key.name, settings.model?.current, settings.reasoning?.current)
        .map { it.activityTitle() }
    access {
        addEvent("turn:profile", "profile", null, Json.encodeToString(verified), token)
        acknowledge(token)
    }
    return verified.joinToString(" · ")
}
