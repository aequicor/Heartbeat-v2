package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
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
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.replyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallLimits
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AgentPermissionTest {

    private companion object {
        const val MillisPerMinute = 60_000L
        const val ImageToolError = "[Turn failed: unsupported_parameter Part type input_image is not supported " +
            "in function_call_output: text parts only (Turn execution failed). " +
            "This reply was not completed — resolve the cause above, then resend.]"
        val PollSeconds = ToolCallWatchdog.PollMillis.milliseconds
    }

    private val testThreads = SkillTestDispatchers()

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

    private val clock = TestClock()
    private val limits = ToolCallLimits(
        commandMillis = 10 * MillisPerMinute, toolMillis = 2 * MillisPerMinute, interruptions = 3,
    )
    private val guarded: () -> ToolCallWatchdog get() = { ToolCallWatchdog(limits) { clock.nanos } }

    @Test
    fun longCommandIsStoppedAndTheSameSessionContinues() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            engine.running(build("gradlew assembleDebug"))
            tick(39)
            assertEquals(0, engine.cancellations)

            tick()
            assertEquals(1, engine.cancellations)
            assertEquals(
                "Вызов «gradlew assembleDebug» шёл дольше 10 мин и остановлен. Агент продолжит работу в той же сессии.",
                engine.notices.single().title,
            )
            // Nothing is sent while the engine is still stopping the turn.
            assertEquals(1, engine.prompts.size)
            engine.cancelled()
            val continuation = engine.sent.receive()
            assertTrue(continuation.text.contains("exceeded the time limit"))
            assertTrue(continuation.text.contains("Check the current state first"))
            assertTrue(continuation.turnId != turn.turnId)
            assertEquals(turn.validatedSettings, continuation.validatedSettings)
            assertEquals(0, engine.closed)
            engine.complete(continuation)
            assertEquals("done", run.await().text)
            assertEquals(2, engine.prompts.size)
            assertEquals(1, engine.closed)
        }

    @Test
    fun fourthLongCallStopsTheStageInsteadOfAnotherInterruption() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { assertFailsWith<IllegalStateException> { ask() } }
            repeat(limits.interruptions) { index ->
                engine.sent.receive()
                engine.running(build("gradlew test #$index"))
                tick(40)
                assertEquals(index + 1, engine.cancellations)
                engine.cancelled()
            }
            engine.sent.receive()
            engine.running(build("gradlew test #3"))
            tick(40)

            val message = run.await().message.orEmpty()
            assertTrue(message.contains("«gradlew test #3» снова превысил предел времени (10 мин)"), message)
            assertTrue(message.contains("после 3 прерываний"), message)
            // The stage releases its session: the running turn is stopped, and nothing more is sent.
            assertEquals(4, engine.cancellations)
            assertEquals(4, engine.prompts.size)
            assertEquals(3, engine.notices.size)
        }

    @Test
    fun sleepOfTheComputerLeavesTheCallItsRemainingTime() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            engine.sent.receive()
            engine.running(build("gradlew assembleDebug"))
            tick(39)

            // The computer sleeps for two hours, and the process with it.
            clock.nanos += 2.hours.inWholeNanoseconds
            tick()
            assertEquals(0, engine.cancellations)
            tick()
            assertEquals(1, engine.cancellations)

            engine.cancelled()
            val continuation = engine.sent.receive()
            assertTrue(continuation.text.contains("exceeded the time limit"))
            engine.complete(continuation)
            assertEquals("done", run.await().text)
            assertEquals(2, engine.prompts.size)
        }

    @Test
    fun aCallBoundedByTheAgentIsLeftToItsOwnLimit() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            engine.running(build("gradlew test", timeoutMillis = 20 * MillisPerMinute))
            tick(60)

            assertEquals(0, engine.cancellations)
            assertEquals(listOf(turn.text), engine.prompts)
            engine.complete(turn)
            assertEquals("done", run.await().text)
        }

    @Test
    fun intermediateCommandsDoNotDetermineTheFinalBuildStatus() = withAgent { engine, ask ->
        val run = async { ask() }
        val event = engine.sent.receive()
        val failure = "e: file:///shared/DetailTemplate.kt:47:22 Unresolved reference 'fillMaxWidth'."
        val commands = listOf("gradlew :shared:compileKotlinJvm", "npm run build", "./custom-compile")
        val errors = commands.map { command ->
            build(command).copy(
                status = ToolCallStatus.FAILED,
                output = listOf(ToolOutput.Command("", failure, 1)),
            )
        }
        val retry = build("./project-check").copy(
            status = ToolCallStatus.COMPLETED,
            output = listOf(ToolOutput.Command("OK", "", 0)),
        )
        val done = SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("done")))
        engine.completeWith(event, errors + listOf(retry, done))
        val answer = run.await()
        assertEquals("done", answer.text)
        assertTrue(engine.events.any { it.kind == "tool" && it.status == "failed" })
        assertNull(answer.compiled)
        assertNull(answer.diagnostic)
    }

    private fun build(command: String, timeoutMillis: Long? = null) = SessionTimelineItem.ToolCall(
        "build-$command", "bash", ToolCallStatus.IN_PROGRESS,
        kind = ToolCallKind.EXECUTE, command = command, timeoutMillis = timeoutMillis,
    )

    /** Waits for [count] polls of a silent turn, 15 seconds of the test clock apart. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun TestScope.tick(count: Int = 1) {
        repeat(count) {
            clock.nanos += PollSeconds.inWholeNanoseconds
            advanceTimeBy(PollSeconds)
            runCurrent()
        }
    }

    private class TestClock {
        var nanos = 0L
    }

    @Test
    fun brokenHypothesesAreCorrectedTwiceInTheSameSession() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        engine.complete(original)
        val first = engine.sent.receive()
        assertEquals(0, engine.closed)
        assertTrue(first.promptFiles.isEmpty())
        assertFalse(original.text in first.text)
        engine.completeWith(first, listOf())
        val second = engine.sent.receive()
        assertEquals(0, engine.closed)
        val text = """[{"prompt":"New"}]"""
        engine.completeWith(second, listOf(SessionTimelineItem.AgentMessage("new", listOf(SessionContent.Text(text)))))
        assertEquals(text, run.await().text)
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun unreadableHypothesesStopAfterThreeCompletedTurns() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        repeat(3) { engine.completeWith(engine.sent.receive(), listOf()) }
        assertTrue("двух исправлений" in run.await().message.orEmpty())
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun correctionDoesNotReopenADisconnectedSession() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.sent.receive()
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Failed)
        run.await()
        assertEquals(0, engine.reopened)
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun interruptedAuthoringTurnIsNeverCorrected() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Idle, SessionTurn.Status.Stopped, SessionTurn.StopReason.MaxTokens)
        assertTrue("лимит токенов" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun unexpectedPermissionDuringFormatCorrectionStopsTheTurn() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.sent.receive()
        val permission = PendingPermission(
            "extra", "tool", "Unexpected", listOf(PermissionOption("yes", "Yes", "allow_once")),
        )
        engine.requestPermission(permission)
        assertTrue("новое действие" in run.await().message.orEmpty())
        assertTrue(engine.answers.isEmpty())
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun evaluatorReadsOneReportSplitAcrossMessages() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val report = """{"rows":[{"id":1,"level":2,"evidence":"checked"}],"regressions":[]}"""
        engine.completeWith(original, listOf(
            SessionTimelineItem.AgentMessage("a", listOf(SessionContent.Text(report.take(30)))),
            SessionTimelineItem.AgentMessage("b", listOf(SessionContent.Text(report.drop(30)))),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(report, run.await().text)
    }

    @Test
    fun evaluatorCorrectsOnlyBrokenRowsInTheOriginalSession() = withAgent(phase = "Оценка") { engine, ask ->
        fun message(id: String, text: String) = SessionTimelineItem.AgentMessage(id, listOf(SessionContent.Text(text)))
        val run = async { ask() }
        val original = engine.sent.receive()
        val first = """{"rows":[{"id":1,"level":3,"evidence":"confirmed"},
            {"id":2,"level":"2","evidence":"partial"}],"regressions":[]}"""
        engine.completeWith(original, listOf(message("a", first)))
        val correction = engine.sent.receive()
        assertTrue("rows[1].level" in correction.text)
        assertEquals(0, engine.closed)
        assertTrue(correction.promptFiles.isEmpty())
        engine.completeWith(correction, listOf(message("b", """{"rows":[""")))
        val second = engine.sent.receive()
        assertEquals(0, engine.closed)
        val fixed = """{"rows":[{"id":2,"level":2,"evidence":"partial"}],"regressions":[]}"""
        engine.completeWith(second, listOf(message("c", fixed.take(20)), message("d", fixed.drop(20))))
        val report = run.await()
        assertTrue("confirmed" in report.text && "partial" in report.text)
        assertEquals(2, engine.notices.size)
        assertEquals(3, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun splitExclusions() = splitReply(Format.Exclusions, """{"paths":["build","out"]}""")

    @Test
    fun splitHypotheses() = splitReply(Format.Hypotheses, """[{"prompt":"Check index [1]"}]""")

    @Test
    fun splitDiscussion() = splitReply(Format.Discussion, """{"reply":"Проверю папку"}""")

    @Test
    fun splitDiscussionEdit() = splitReply(Format.Discussion, """[{"prompt":"New version"}]""")

    @Test
    fun splitCriteria() = splitReply(Format.Criteria, """{"criteria":[{"title":"A","levels":["a","b","c"]}]}""")

    @Test
    fun splitCommand() = splitReply(Format.Command, """{"kind":"Answer","message":"Готово"}""")

    @Test
    fun splitEdits() = splitReply(Format.Edits, """{"edits":[{"line":1,"replacement":"x"}]}""")

    @Test
    fun splitFiles() = splitReply(Format.Files, """{"files":[{"source":1,"edits":[]}]}""")

    @Test
    fun splitRegressions() = splitReply(Format.Regressions, """{"regressions":["one"]}""")

    @Test
    fun freeTextUsesTheLastMessageEvenWhenThePartsLookLikeJson() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(part("a", "["), part("b", "1]")))
        assertEquals("1]", run.await().text)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun correctionReadsTheWholeNewArrayAndDoesNotUseReasoning() = withAgent(format = Format.Hypotheses) { engine, ask ->
        val run = async { ask() }
        val malformed = """[{"prompt":"ok"},{"prompt":42}]"""
        engine.completeWith(engine.sent.receive(), listOf(part("a", malformed)))
        val correction = engine.sent.receive()
        val fixed = """[{"prompt":"ok"},{"prompt":"updated"}]"""
        engine.completeWith(correction, listOf(
            part("b", fixed.take(10)), part("reason", "thinking").copy(reasoning = true), part("c", fixed.drop(10)),
        ))
        assertEquals(fixed, run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun commandCannotBeExtractedFromASplitMarkdownExample() = withAgent(format = Format.Command) { engine, ask ->
        val run = async { ask() }
        val command = """{"kind":"Trial","message":"EXAMPLE"}"""
        engine.completeWith(engine.sent.receive(), listOf(part("a", "```json\n"), part("b", command), part("c", "\n```")))
        runCurrent()
        assertEquals(2, engine.prompts.size)
        val answer = """{"kind":"Answer","message":"Done"}"""
        engine.completeWith(engine.sent.receive(), listOf(part("d", answer)))
        assertEquals(answer, run.await().text)
    }

    @Test
    fun fragmentsCannotCrossAToolOrUserMessage() {
        val boundaries = listOf(
            SessionTimelineItem.ToolCall("id", "read", ToolCallStatus.COMPLETED),
            SessionTimelineItem.UserMessage("user", listOf(SessionContent.Text("Next"))),
        )
        for (boundary in boundaries) withAgent(format = Format.Exclusions) { engine, ask ->
            val run = async { ask() }
            val first = engine.sent.receive()
            val text = """{"paths":["cache"]}"""
            engine.completeWith(first, listOf(part("a", text.take(11)), boundary, part("b", text.drop(11))))
            runCurrent()
            assertEquals(2, engine.prompts.size)
            engine.completeWith(engine.sent.receive(), listOf(part("c", text)))
            assertEquals(text, run.await().text)
        }
    }

    @Test
    fun splitCriteriaFollowingAProgressMessage() = withAgent(format = Format.Criteria) { engine, ask ->
        val run = async { ask() }
        val json = """{"criteria":[{"title":"Order","levels":["a","b","c"]}]}"""
        engine.completeWith(engine.sent.receive(), listOf(
            part("progress", "Определяю критерии"),
            part("open", "```json\n" + json.take(15)),
            part("end", json.drop(15) + "\n```"),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(json, run.await().text)
    }

    @Test
    fun brokenSplitDiscussionEditIsNotMistakenForText() = withAgent(format = Format.Discussion) { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(part("a", """[{"prompt":"""), part("b", "oops}]")))
        runCurrent()
        assertEquals(2, engine.prompts.size)
        val text = """[{"prompt":"Corrected"}]"""
        engine.completeWith(engine.sent.receive(), listOf(part("c", text)))
        assertEquals(text, run.await().text)
    }

    @Test
    fun invalidSecondCriterionGetsOneCorrectionInTheSameSession() = withAgent(format = Format.Criteria) { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val good = """{"criteria":[{"title":"A","levels":["a","b","c"]},
            {"title":"B","levels":["d","e","f"],"gate":2}]}"""
        val bad = good.replace(":2", ":\"2\"")
        engine.completeWith(original, listOf(part("first", bad.take(30)), part("last", bad.drop(30))))
        val correction = engine.sent.receive()
        assertTrue("gate" in correction.text)
        assertTrue(correction.promptFiles.isEmpty())
        assertEquals(0, engine.closed)
        engine.completeWith(correction, listOf(part("corrected", good.take(45)), part("tail", good.drop(45))))
        assertEquals(good, run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerImageToolErrorSkipsJsonCorrections() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val original = engine.sent.receive()
        engine.completeWith(original, listOf(
            part("status", "Проверю изображение разметки"),
            SessionTimelineItem.ToolCall("read", "Read .attachment-test.png", ToolCallStatus.COMPLETED),
            part("error", ImageToolError),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        val message = run.await().message.orEmpty()
        assertTrue("input_image" in message && "function_call_output" in message)
        assertTrue("текст" in message)
        assertFalse("JSON" in message)
        assertTrue(engine.notices.isEmpty())
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerImageToolErrorDuringCorrectionStopsImmediately() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.complete(engine.sent.receive())
        engine.completeWith(engine.sent.receive(), listOf(part("error", ImageToolError)))
        runCurrent()
        assertEquals(2, engine.prompts.size)
        assertTrue("unsupported_parameter" in run.await().message.orEmpty())
        assertEquals(1, engine.notices.size)
    }

    @Test
    fun providerImageToolErrorQuotedByEvaluatorIsEvidence() = withAgent(phase = "Оценка") { engine, ask ->
        val run = async { ask() }
        val answer = """{"rows":[{"id":1,"level":null,"evidence":"$ImageToolError"}],"regressions":[]}"""
        engine.completeWith(engine.sent.receive(), listOf(part("report", answer)))
        assertEquals(answer, run.await().text)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun providerImageToolErrorSplitAfterProgressIsStillTerminal() = withAgent(phase = "Гипотезы") { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(
            part("status", "Проверяю вложение"),
            part("start", ImageToolError.take(8)),
            part("end", ImageToolError.drop(8)),
        ))
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertTrue("unsupported_parameter" in run.await().message.orEmpty())
        assertTrue(engine.notices.isEmpty())
    }

    @Test
    fun workerImageRefusalCannotPassAsTheTaskAnswer() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(
            SessionTimelineItem.ToolCall("read", "Read image.png", ToolCallStatus.COMPLETED),
            part("start", ImageToolError.take(11)),
            part("end", ImageToolError.drop(11)),
        ))
        assertTrue("input_image" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
        assertTrue(engine.notices.isEmpty())
    }

    @Test
    fun sharedResearchRejectsImageRefusal() = withAgent(phase = AgentDataSource.PreparationPhase) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf(part("error", ImageToolError)))
        assertTrue("function_call_output" in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun workerCanQuoteImageRefusalInAReport() = withAgent { engine, ask ->
        val run = async { ask() }
        val quote = "Ошибка из журнала: $ImageToolError"
        engine.completeWith(engine.sent.receive(), listOf(part("answer", quote)))
        assertEquals(quote, run.await().text)
    }

    private fun part(id: String, text: String) = SessionTimelineItem.AgentMessage(id, listOf(SessionContent.Text(text)))

    private fun splitReply(format: Format, json: String) = withAgent(format = format) { engine, ask ->
        val run = async { ask() }
        val parts = json.chunked(7).mapIndexed { id, text ->
            SessionTimelineItem.AgentMessage("part-$id", listOf(SessionContent.Text(text)))
        }
        engine.completeWith(engine.sent.receive(), parts)
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(json, run.await().text)
    }

    private fun withAgent(
        hasChanges: (suspend () -> Boolean)? = null,
        watchdog: () -> ToolCallWatchdog = { ToolCallWatchdog() },
        phase: String = "Исполнение",
        format: Format = Format.Text,
        block: suspend TestScope.(TestEngine, suspend () -> AgentDataSource.Reply) -> Unit,
    ) = runTest(timeout = 10.seconds) {
        val io = StandardTestDispatcher(testScheduler)
        val folder = Files.createTempDirectory("agent-reconnect").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(
                engine, dao, replyCorrection(), {},
                { line ->
                    engine.logs += line
                    if (line.startsWith("Восстановление связи")) engine.recovering.trySend(line)
                },
                { engine.events += it }, {}, io, watchdog = watchdog,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            block(engine) {
                val message = when (phase) {
                    "Гипотезы" -> input.copy(prompt = "Original").render(PromptStage.Hypotheses)
                    "Оценка" -> input.copy(prompt = "Original").render(PromptStage.Evaluation)
                    else -> PromptMessage("ORIGINAL_USER_PROMPT", "", format = format)
                }
                agent.ask(input, folder.toString(), phase, message,
                    hasExecutionChanges = hasChanges)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }
}
