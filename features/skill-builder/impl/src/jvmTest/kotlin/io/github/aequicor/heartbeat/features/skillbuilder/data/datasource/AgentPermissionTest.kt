package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DraftEngineLease
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.replyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal class AgentPermissionTest : AgentDataSourceFixture() {

    private val testThreads = SkillTestDispatchers()

    private companion object {
        const val Approve = "approve"

        /** A request whose approval switches the access mode, as agents ask to leave a read-only mode. */
        fun modeSwitch() = PendingPermission(
            "switch", "tool-switch", "Ready to code?",
            listOf(
                PermissionOption(Approve, "Approve", "allow_once"),
                PermissionOption("reject", "Reject", "reject_once"),
            ),
        )
    }

    @Test
    fun eachRequestRequiresItsOwnAnswerDespiteReplaysAndDelayedRemoval() = runBlocking {
        val folder = Files.createTempDirectory("agent-requests").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine()
            val requests = Channel<List<AgentRequest>>(Channel.UNLIMITED)
            val agent = AgentDataSourceImpl(
                engine, dao, replyCorrection(),
                { entries -> if (entries.none { it.acknowledged }) requests.trySend(entries) },
                {}, {}, {}, testThreads.io,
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
    fun assistantPermissionRequestsWaitForTheOperator() = dialog(TestEngine()) { chat ->
        coroutineScope {
            val reply = async { chat.ask() }
            val first = chat.awaitRequests()
            assertEquals(listOf("one", "two"), first.map { it.id })
            assertTrue(first.all { it.permission })
            // The dialog answers or declines nothing on the operator's behalf.
            assertTrue(chat.engine.answers.isEmpty())
            chat.agent.answer(first[0], "no", mapOf())
            assertEquals(listOf(first[1]), chat.requests.receive())
            chat.agent.answer(first[1], "proceed_once", mapOf())
            val question = chat.requests.receive().single()
            assertFalse(question.permission)
            chat.agent.answer(question, "decline", mapOf())
            assertTrue(chat.requests.receive().isEmpty())
            assertEquals("done", reply.await().text)
        }
        assertEquals(SessionEvent.AnswerPermission("one", "no"), chat.engine.answers[0])
        assertEquals(SessionEvent.AnswerPermission("two", "proceed_once"), chat.engine.answers[1])
        assertTrue(chat.engine.answers[2] is SessionEvent.AnswerQuestionnaire)
    }

    @Test
    fun operatorApprovedModeChangeContinuesTheTurn() = dialog(TestEngine(scripted = true).apply {
        modeAfterApproval = Approve to "workspace-write"
    }) { chat ->
        coroutineScope {
            val reply = async { chat.ask() }
            val event = chat.engine.sent.receive()
            chat.engine.requestPermission(modeSwitch())
            val request = chat.awaitRequests().single()
            assertEquals(Approve, request.allowOnce)
            chat.agent.answer(request, Approve, mapOf())
            chat.engine.complete(event)
            assertEquals("done", reply.await().text)
        }
        val notice = "Режим доступа изменён по решению оператора: read-only → workspace-write"
        assertEquals(listOf(notice), chat.logs.filter { notice in it })
    }

    @Test
    fun modeChangeWithoutApprovalStillStopsTheTurn() = dialog(TestEngine(scripted = true).apply {
        modeAfterApproval = "reject" to "workspace-write"
    }) { chat ->
        coroutineScope {
            val reply = async { assertFailsWith<IllegalStateException> { chat.ask() } }
            chat.engine.sent.receive()
            chat.engine.requestPermission(modeSwitch())
            chat.agent.answer(chat.awaitRequests().single(), "reject", mapOf())
            val failure = reply.await()
            assertEquals("Режим изменился. Исполнение остановлено.", failure.message)
        }
    }

    private class Dialog(
        val engine: TestEngine,
        val agent: AgentDataSource,
        val requests: Channel<List<AgentRequest>>,
        val logs: List<String>,
        val input: Experiment,
        val directory: String,
    ) {
        /** One analytical question of the experiment-agent dialog. */
        suspend fun ask(): AgentDataSource.Reply =
            agent.ask(input, directory, AgentDataSource.AssistantPhase, PromptMessage("Analyse", ""))

        /** The first published list that carries a request. */
        suspend fun awaitRequests(): List<AgentRequest> {
            var entries = requests.receive()
            while (entries.isEmpty()) entries = requests.receive()
            return entries
        }
    }

    /** An experiment-agent dialog on a private engine inside its own workspace lease. */
    private fun dialog(engine: TestEngine, test: suspend (Dialog) -> Unit) = runBlocking {
        val folder = Files.createTempDirectory("chat-requests").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val shared = TestEngine(scripted = true)
            val requests = Channel<List<AgentRequest>>(Channel.UNLIMITED)
            val logs = mutableListOf<String>()
            val facade = object : AiEngineFacade by shared {
                override fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String?): AiEngine? = engine
            }
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val agent = AgentDataSourceImpl(
                facade, dao, replyCorrection(),
                { entries -> if (entries.none { it.acknowledged }) requests.trySend(entries) },
                { logs += it }, {}, {}, testThreads.io,
            )
            val input = Experiment("project", engine = shared.key.id)
            dao.save(input)
            val directory = folder.toString()
            withTimeout(10_000) {
                DraftEngineLease.use(analysisDirectory = directory) {
                    agent.discover(input, directory)
                    test(Dialog(engine, agent, requests, logs, input, directory))
                }
            }
            assertEquals(1, engine.disposed)
            assertTrue(shared.prompts.isEmpty())
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun executorQuestionnaireIsDeclinedAutomaticallyWhileTheSeriesRuns() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.sent.receive()
        engine.questionnaire(SessionQuestionnaire("q-1", "Нужны уточнения по задаче", listOf()))
        assertEquals("done", run.await().text)
        val expected: List<SessionEvent> = listOf(
            SessionEvent.AnswerQuestionnaire("q-1", QuestionnaireAnswer.Decline),
        )
        assertEquals(expected, engine.answers)
        assertTrue("Запрос агента отклонён автоматически: серия идёт без оператора" in engine.logs)
    }

    @Test
    fun completedReplySurvivesCloseTimeoutAndOnlyReleaseIsRetried() = runBlocking {
        val folder = Files.createTempDirectory("agent-close-timeout").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true).apply { closeTimeouts = 1 }
            val agent = AgentDataSourceImpl(engine, dao, replyCorrection(), {}, {}, {}, {}, testThreads.io)
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint", usesVariantPrompt = true)
            dao.begin(snapshot, folder.toString(), folder.toString())
            val row = ExecutionResult("execution", "baseline", 1)
            dao.start(snapshot.id, row)
            withTimeout(10_000) {
                val result = async {
                    agent.ask(input, folder.toString(), "Исполнение", PromptMessage("review", ""), snapshot.id, row.id)
                }
                engine.complete(engine.sent.receive())
                assertEquals("done", result.await().text)
            }
            assertEquals(1, dao.access { unconfirmedSessions(snapshot.id).executeAsList().size })
            agent.verifyRelease(snapshot.id)
            assertTrue(dao.access { unconfirmedSessions(snapshot.id).executeAsList().isEmpty() })
            assertEquals(2, engine.closed)
            assertEquals(1, engine.prompts.size)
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
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val events = mutableListOf<ExecutionResult.Activity>()
            val agent = AgentDataSourceImpl(
                engine, dao, replyCorrection(), {}, {}, { events += it }, {}, testThreads.io,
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
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(
                engine, dao, replyCorrection(), {}, {}, {}, {}, testThreads.io,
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
        assertEquals(listOf("ORIGINAL_USER_PROMPT"), engine.prompts)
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
        assertTrue("only a brief summary" in summary.text)
        assertTrue(summary.promptFiles.isEmpty())
        assertEquals(task.validatedSettings, summary.validatedSettings)
        assertEquals(0, engine.closed)
        engine.complete(summary)
        assertEquals("done", run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun stoppedCriteriaReportTheReasonWithoutResending() {
        val reasons = mapOf(
            SessionTurn.StopReason.MaxTokens to "лимит токенов",
            SessionTurn.StopReason.MaxTurnRequests to "лимит запросов",
            SessionTurn.StopReason.Refusal to "отказалась",
            SessionTurn.StopReason.Cancelled to "отменён",
        )
        for ((reason, text) in reasons) {
            withAgent(phase = "Критерии") { engine, ask ->
                val run = async { assertFailsWith<IllegalStateException> { ask() } }
                engine.sent.receive()
                engine.interrupt(SessionStatus.Idle, SessionTurn.Status.Stopped, reason)
                assertTrue(text in run.await().message.orEmpty(), reason.name)
                assertEquals(1, engine.prompts.size)
            }
        }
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
    fun silentTurnContinuesAfterSleepWithoutResending() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        delay(8.hours)
        assertTrue(run.isActive)
        assertEquals(0, engine.closed)
        engine.complete(turn)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(0, engine.cancellations)
        assertEquals(listOf(turn.text), engine.prompts)
    }

    @Test
    fun silentTurnCanStillBeStoppedAfterSleep() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        delay(8.hours)
        assertTrue(run.isActive)
        run.cancelAndJoin()
        assertEquals(1, engine.cancellations)
        assertEquals(1, engine.closed)
        assertEquals(listOf(turn.text), engine.prompts)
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
        assertTrue(continuation.text.contains("Resume the previous task"))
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
        assertTrue(continuation.text.contains("Resume the previous task"))
        engine.complete(continuation)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
    }

    @Test
    fun providerFailureBeforeFirstChunkContinuesInPlaceWithoutReplayingThePrompt() = withAgent { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val error = "Internal error: turn failed: Не удалось подключиться к провайдеру ИИ."
        engine.interrupt(SessionStatus.Failed(error), SessionTurn.Status.SendFailed)
        val next = engine.sent.receive()
        assertTrue(next.text.contains("Resume the previous task"))
        assertFalse(next.text.contains(original.text))
        assertTrue(next.promptFiles.isEmpty())
        assertEquals(original.validatedSettings, next.validatedSettings)
        assertTrue(original.turnId != next.turnId)
        engine.complete(next)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerRetriesShareOneBudgetAndKeepTheFinalReason() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val reason = "Internal error: turn failed: Connection error.: connect ECONNREFUSED 127.0.0.1:49617"
        repeat(7) {
            engine.sent.receive()
            engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.SendFailed)
        }
        val message = run.await().message.orEmpty()
        assertTrue("6 попыток" in message)
        assertTrue("ECONNREFUSED" in message)
        assertEquals(1, engine.prompts.count { it == "ORIGINAL_USER_PROMPT" })
        assertEquals(7, engine.prompts.size)
    }

    @Test
    fun aProviderMessageWithoutATurnFailureCannotTriggerAnotherPrompt() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        val reason = "Не удалось подключиться к провайдеру ИИ."
        engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.SendFailed)
        assertTrue(reason in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun providerAuthenticationFailureDoesNotRetry() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        val reason = "Internal error: turn failed: Не удалось подключиться к провайдеру ИИ. HTTP 401"
        engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.Failed)
        assertTrue("401" in run.await().message.orEmpty())
        assertTrue(engine.recovering.tryReceive().isFailure)
        assertEquals(1, engine.prompts.size)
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
}
