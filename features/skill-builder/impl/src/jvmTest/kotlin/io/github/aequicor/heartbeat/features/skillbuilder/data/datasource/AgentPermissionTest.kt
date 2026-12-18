package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionListConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionPage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class AgentPermissionTest {

    @Test
    fun eachRequestRequiresItsOwnAnswerDespiteReplaysAndDelayedRemoval() = runBlocking {
        val folder = Files.createTempDirectory("agent-requests").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, Dispatchers.IO, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine()
            val requests = Channel<List<AgentRequest>>(Channel.UNLIMITED)
            val agent = AgentDataSourceImpl(
                engine, dao,
                { entries -> if (entries.none { it.acknowledged }) requests.trySend(entries) },
                {}, {}, {}, Dispatchers.IO,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            val prompt = PromptMessage("Check the filter.", "")
            suspend fun ask() = agent.ask(input, folder.toString(), "stage", prompt)
            withTimeout(10_000) {
                val run = async { ask() }
                val first = requests.receive()
                assertEquals(listOf("one", "two"), first.map { it.id })
                assertTrue(engine.answers.isEmpty())
                agent.answer(first[0], "no", mapOf())
                agent.answer(first[0], "no", mapOf())
                assertEquals(listOf(first[1]), requests.receive())
                assertEquals(1, engine.answers.size)
                val command = first[1]
                assertEquals("proceed_once", command.allowOnce)
                agent.answer(command, "proceed_once_and_switch_to_default", mapOf())
                agent.answer(command, "proceed_always_project", mapOf())
                assertEquals(1, engine.answers.size)
                agent.answer(command, "proceed_once", mapOf())
                val question = requests.receive().single()
                assertFalse(question.permission)
                assertEquals("question", question.id)
                agent.answer(question, "decline", mapOf())
                assertTrue(requests.receive().isEmpty())
                assertEquals("done", run.await().text)
                assertEquals(3, engine.answers.size)
                assertEquals(SessionEvent.AnswerPermission("one", "no"), engine.answers[0])
                assertEquals(SessionEvent.AnswerPermission("two", "proceed_once"), engine.answers[1])
                assertTrue(engine.answers[2] is SessionEvent.AnswerQuestionnaire)
                assertEquals(AgentDataSource.Delivery.NoOutstandingAnswer, agent.checkDelivery(input.id))

                val next = async { ask() }
                val fresh = requests.receive().single()
                assertTrue(fresh.session != first[0].session)
                agent.answer(first[0], "no", mapOf())
                assertEquals(3, engine.answers.size)
                agent.answer(fresh, "yes", mapOf())
                assertEquals("done", next.await().text)
                assertEquals(SessionEvent.AnswerPermission("one", "yes"), engine.answers.last())
                assertEquals(listOf(prompt.text, prompt.text), engine.prompts)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun evaluatorPromptIsPublishedBeforeTurn() = runBlocking {
        val folder = Files.createTempDirectory("agent-evaluator").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, Dispatchers.IO, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val events = mutableListOf<ExecutionResult.Activity>()
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, { events += it }, {}, Dispatchers.IO,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            withTimeout(10_000) {
                val run = async {
                    agent.ask(input, folder.toString(), "Оценка", PromptMessage("score this", ""))
                }
                val turn = engine.sent.receive()
                engine.completeWith(turn, listOf(
                    SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("ok"))),
                ))
                assertEquals("ok", run.await().text)
            }
            assertTrue(events.any {
                it.phase == "Оценка" && it.kind == "prompt" && "score this" in it.detail
            })
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun evaluatorWithSelectedWriteModeStartsIsolatedReview() = runBlocking {
        val folder = Files.createTempDirectory("agent-evaluator-write").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, Dispatchers.IO, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, {}, {}, Dispatchers.IO,
            )
            val base = Experiment("project", engine = engine.key.id)
            val input = base.withAssessment(
                EngineProfile(engine.key.id, mode = "workspace-write"),
            ).forRole(evaluating = true)
            assertTrue(input.writeInProject)
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint")
            dao.begin(snapshot, folder.toString(), folder.toString(), generation = true)
            dao.start(snapshot.id, ExecutionResult("execution", "baseline", 1))
            withTimeout(10_000) {
                val run = async {
                    agent.ask(
                        input, folder.toString(), "Оценка", PromptMessage("score this", ""),
                        snapshot = snapshot.id, execution = "execution", isolatedReview = true,
                    )
                }
                val turn = engine.sent.receive()
                engine.completeWith(turn, listOf(
                    SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("ok"))),
                ))
                assertEquals("ok", run.await().text)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun oneTimeApprovalMustBeUnambiguousAndPreserveTheMode() = runBlocking {
        val session = TestEngine().getOrCreateSession(SessionConfig())
        val plain = PermissionOption("proceed_once", "Allow", "allow_once")
        val switch = PermissionOption("proceed_once_and_switch_to_default", "Switch", "allow_once")
        val always = PermissionOption("always", "Always", "allow_always")
        fun mapped(vararg options: PermissionOption) =
            PendingPermission("one", "tool", "Run check", options.toList()).toRequest(session)

        assertEquals(plain.id, mapped(plain, switch).allowOnce)
        assertEquals(plain.id, mapped(switch, plain, plain).allowOnce)
        assertEquals(null, mapped(switch).allowOnce)
        assertEquals(null, mapped(always).allowOnce)
        assertEquals(null, mapped(plain, always.copy(id = plain.id)).allowOnce)
        val collision = mapped(plain, plain.copy(kind = "reject_once"))
        assertEquals(null, collision.allowOnce)
        assertEquals(setOf("cancel"), collision.options.keys)
        assertEquals(null, mapped(plain.copy(id = "a"), plain.copy(id = "b")).allowOnce)
        assertFalse(mapped(always).approvalOffered)
    }

    @Test
    fun completedExecutionWithChangesNeedsNoChatMessage() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.completeWith(turn, listOf(
            SessionTimelineItem.AgentMessage("reason", listOf(SessionContent.Text("private")), reasoning = true),
            SessionTimelineItem.AgentMessage("empty", listOf(SessionContent.Text("   "))),
        ))
        assertEquals("", run.await().text)
        assertEquals(listOf("task"), engine.prompts)
        assertEquals(1, engine.closed)
    }

    @Test
    fun emptyExecutionAsksOnlyForTheSummaryInTheSameSession() = withAgent(hasChanges = { false }) { engine, ask ->
        val run = async { ask() }
        val task = engine.sent.receive()
        engine.completeWith(task, listOf())
        val summary = engine.sent.receive()
        assertTrue(summary.turnId != task.turnId)
        assertFalse(task.text in summary.text)
        assertTrue("только краткий текстовый итог" in summary.text)
        assertTrue(summary.promptFiles.isEmpty())
        assertEquals(task.validatedSettings, summary.validatedSettings)
        assertEquals(0, engine.closed)
        engine.complete(summary)
        assertEquals("done", run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun stoppedWorkerCannotTriggerAnotherPromptOrSkipFailure() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Idle, SessionTurn.Status.Stopped)
        assertEquals("Агент не завершил задачу", run.await().message)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun secondEmptyReplyCannotTriggerAnotherRequest() = withAgent(hasChanges = { false }) { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf())
        engine.completeWith(engine.sent.receive(), listOf())
        assertTrue("после запроса итога" in result.await().message.orEmpty())
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun emptyChunkDoesNotEraseTheLastVisibleReply() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(
            SessionTimelineItem.AgentMessage("message", listOf(SessionContent.Text("result"))),
            SessionTimelineItem.AgentMessage("blank", listOf(SessionContent.Text("\n"))),
        ))
        assertEquals("result", run.await().text)
    }

    @Test
    fun emptyStructuredReplyRemainsAnError() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf())
        assertEquals("Нет ответа агента", run.await().message)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun transientLossKeepsTheRunningTurnAndWaitsForItsOwnCompletion() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Running)
        engine.recovering.receive()
        assertEquals(0, engine.closed)
        engine.complete(turn)
        assertEquals("done", run.await().text)
        assertEquals(1, engine.prompts.size)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.closed)
    }

    @Test
    fun transportRestartReopensByKeyAndContinuesOnlyInTheRecoveredHistory() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.state.value = AiEngineState.Failed("ACP agent disconnected")
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Failed)
        val continuation = engine.sent.receive()
        assertEquals(1, engine.reopened)
        assertEquals(listOf("mode:read-only", "model:selected"), engine.restoredSettings)
        assertEquals(turn.validatedSettings, continuation.validatedSettings)
        assertEquals(0, engine.closed)
        assertTrue(continuation.text.contains("Продолжи"))
        assertFalse(continuation.text.contains(turn.text))
        assertTrue(continuation.turnId != turn.turnId)
        engine.complete(continuation)
        assertEquals("done", run.await().text)
        assertEquals(1, engine.closed)
    }

    @Test
    fun retriesConfirmedRejectionButNeverReplaysAcceptedWork() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("HTTP 503"), SessionTurn.Status.Rejected)
        val retry = engine.sent.receive()
        assertEquals(turn.text, retry.text)
        assertTrue(turn.turnId != retry.turnId)
        engine.interrupt(SessionStatus.Failed("ECONNRESET"), SessionTurn.Status.Failed)
        val continuation = engine.sent.receive()
        assertTrue(continuation.text.contains("Продолжи"))
        engine.complete(continuation)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
    }

    @Test
    fun cancellationDuringUnknownDeliveryClosesWithoutResending() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("request timed out"), SessionTurn.Status.SendFailed)
        repeat(2) { engine.recovering.receive() }
        run.cancelAndJoin()
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun missingHistoryCannotTriggerASecondTask() = withAgent { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.dropHistory = true
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.SendFailed)
        assertTrue("без подтверждения" in result.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun aLateDisconnectDoesNotDiscardAConfirmedReply() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.complete(turn)
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Completed)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun permanentErrorIsReportedImmediatelyWithRedactedReason() = withAgent { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("401 password=confidentialtoken"), SessionTurn.Status.Rejected)
        val message = result.await().message.orEmpty()
        assertTrue("401" in message)
        assertFalse("confidentialtoken" in message)
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    private fun withAgent(
        hasChanges: (suspend () -> Boolean)? = null,
        block: suspend CoroutineScope.(TestEngine, suspend () -> AgentDataSource.Reply) -> Unit,
    ) = runBlocking {
        val folder = Files.createTempDirectory("agent-reconnect").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, Dispatchers.IO, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(engine, dao, {}, { line ->
                if (line.startsWith("Восстановление связи")) engine.recovering.trySend(line)
            }, {}, {}, Dispatchers.IO)
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            withTimeout(10_000) {
                block(engine) {
                    agent.ask(input, folder.toString(), "Исполнение", PromptMessage("task", ""),
                        hasExecutionChanges = hasChanges)
                }
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    private object TestKey : AiEngineKey {

        override val id = "test"
        override val name = "Test"
        override val connection = AiEngineConnection.ACP
        override val description = "Local test"
    }

    private class TestEngine(private val scripted: Boolean = false) : AiEngine, AiEngineFacade {

        override val key = TestKey
        override val state = MutableStateFlow<AiEngineState>(AiEngineState.Ready)
        override val sessions = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())
        override val availableEngines = MutableStateFlow(listOf(key))
        override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(mapOf(key to state.value))
        val answers = mutableListOf<SessionEvent>()
        val prompts = mutableListOf<String>()

        override fun getEngine(key: AiEngineKey): AiEngine = this

        override fun dispatch(event: AiEngineEvent) {
            check(event == AiEngineEvent.Connect)
            state.value = AiEngineState.Ready
        }

        override suspend fun getListSessions(config: SessionListConfig): SessionPage = error("Not used")

        private lateinit var active: TestSession
        val sent = Channel<SessionEvent.SendPrompt>(Channel.UNLIMITED)
        val recovering = Channel<String>(Channel.UNLIMITED)
        val restoredSettings = mutableListOf<String>()
        var dropHistory = false
        var reopened = 0
        var closed = 0

        fun interrupt(status: SessionStatus, outcome: SessionTurn.Status) {
            val current = active.state.value
            val turn = checkNotNull(current.turn).copy(
                status = outcome, accepted = outcome == SessionTurn.Status.Failed,
            )
            active.state.value = current.copy(status = status, turn = turn)
        }

        fun complete(event: SessionEvent.SendPrompt) {
            completeWith(event, listOf(SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("done")))))
        }

        fun completeWith(event: SessionEvent.SendPrompt, messages: List<SessionTimelineItem>) {
            val current = active.state.value
            active.state.value = current.copy(
                status = SessionStatus.Idle,
                turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Completed, accepted = true),
                messages = current.messages.copy(items = current.messages.items + messages),
            )
        }

        override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session {
            if (existing == null) {
                check(!scripted || prompts.isEmpty())
                val created = SessionKey(key, prompts.size.toString(), workingDirectory = config.workingDirectory)
                active = TestSession(created)
            } else {
                check(existing == active.key && existing.workingDirectory == config.workingDirectory)
                check(state.value == AiEngineState.Ready)
                reopened++
                val replay = active.state.value.messages.copy(sync = HistorySyncStatus.AVAILABLE)
                active = TestSession(existing)
                if (!dropHistory) active.state.value = SessionState(SessionStatus.Idle, replay, settings(reset = true))
            }
            return active
        }

        override suspend fun closeSession(key: SessionKey) {
            check(key == active.key)
            closed++
        }

        override suspend fun dispose() = Unit

        private fun settings(reset: Boolean): SessionSettings {
            fun selector(id: String, selected: String, fallback: String) = SessionSettings.Selector(
                id, if (reset) fallback else selected,
                listOf(selected, fallback).map { SessionSettings.Choice(it, it) },
            )
            return SessionSettings(
                model = selector("model", "selected", "other"),
                securityMode = selector("mode", "read-only", "workspace-write"),
            )
        }

        private inner class TestSession(override val key: SessionKey) : Session {

            private val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
            override val state = MutableStateFlow(SessionState(SessionStatus.Idle, window, settings(reset = false)))
            private val grant = PermissionOption("yes", "Grant", "allow_once")
            private val reject = PermissionOption("no", "Reject", "reject_once")
            private val persist = PermissionOption("never", "Never", "reject_always")
            private val choice = PendingPermission("one", "tool", "Question", listOf(grant, persist, reject))
            private val command = PendingPermission(
                "two", "command", "Run check", listOf(
                    PermissionOption("proceed_once_and_switch_to_default", "Switch and allow", "allow_once"),
                    PermissionOption("proceed_always_project", "Always", "allow_always"),
                    PermissionOption("proceed_once", "Allow", "allow_once"),
                    reject,
                ),
            )

            override suspend fun selectSetting(id: String, value: String): SessionSettings {
                restoredSettings += "$id:$value"
                val current = state.value.settings
                val selected = when (id) {
                    "mode" -> current.copy(securityMode = current.securityMode?.copy(current = value))
                    "model" -> current.copy(model = current.model?.copy(current = value))
                    else -> error("Unknown setting")
                }
                state.value = state.value.copy(settings = selected)
                return selected
            }

            override fun dispatch(event: SessionEvent) {
                when (event) {
                    is SessionEvent.SendPrompt -> {
                        prompts.add(event.text)
                        val turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Running)
                        if (scripted) {
                            val user = SessionTimelineItem.UserMessage(turn.id, listOf(SessionContent.Text(event.text)))
                            val history = state.value.messages
                            state.value = state.value.copy(
                                status = SessionStatus.Running, turn = turn,
                                messages = history.copy(items = history.items + user),
                            )
                            sent.trySend(event)
                            return
                        }
                        val permissions = if (prompts.size == 1) {
                            listOf(choice, choice, command)
                        } else listOf(choice)
                        state.value = state.value.copy(
                            status = SessionStatus.AwaitingPermission(permissions), turn = turn,
                        )
                    }
                    is SessionEvent.AnswerPermission -> respond(event, event.requestId)
                    is SessionEvent.CancelPermission -> respond(event, event.requestId)
                    is SessionEvent.AnswerQuestionnaire -> respond(event, event.requestId)
                    else -> error("Unexpected event")
                }
            }

            private fun respond(event: SessionEvent, id: String) {
                answers.add(event)
                val current = state.value
                state.value = when {
                    // Keep the old permission in the snapshot and report unrelated activity.
                    prompts.size == 1 && id == "one" -> current.copy(turn = current.turn?.copy(accepted = true))
                    prompts.size == 1 && id == "two" -> current.copy(
                        status = SessionStatus.AwaitingPermission(listOf(choice)),
                        questionnaires = listOf(SessionQuestionnaire("question", "Choose a label", listOf())),
                    )
                    else -> {
                        val reply = SessionTimelineItem.AgentMessage("done", listOf(SessionContent.Text("done")))
                        current.copy(
                            status = SessionStatus.Idle,
                            messages = window.copy(items = listOf(reply)),
                            turn = current.turn?.copy(status = SessionTurn.Status.Completed),
                            questionnaires = listOf(),
                        )
                    }
                }
            }
        }
    }
}
