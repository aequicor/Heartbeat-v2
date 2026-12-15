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
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
                agent.answer(first[1], "yes", mapOf())
                val question = requests.receive().single()
                assertFalse(question.permission)
                assertEquals("question", question.id)
                agent.answer(question, "decline", mapOf())
                assertTrue(requests.receive().isEmpty())
                assertEquals("done", run.await().text)
                assertEquals(3, engine.answers.size)
                assertEquals(SessionEvent.AnswerPermission("one", "no"), engine.answers[0])
                assertEquals(SessionEvent.AnswerPermission("two", "yes"), engine.answers[1])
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

    private object TestKey : AiEngineKey {

        override val id = "test"
        override val name = "Test"
        override val connection = AiEngineConnection.ACP
        override val description = "Local test"
    }

    private class TestEngine : AiEngine, AiEngineFacade {

        override val key = TestKey
        override val state = MutableStateFlow(AiEngineState.Ready)
        override val sessions = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())
        override val availableEngines = MutableStateFlow(listOf(key))
        override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(mapOf(key to state.value))
        val answers = mutableListOf<SessionEvent>()
        val prompts = mutableListOf<String>()

        override fun getEngine(key: AiEngineKey): AiEngine = this

        override fun dispatch(event: AiEngineEvent) = error("Not used")

        override suspend fun getListSessions(config: SessionListConfig): SessionPage = error("Not used")

        override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session =
            TestSession(SessionKey(key, prompts.size.toString(), workingDirectory = config.workingDirectory))

        override suspend fun closeSession(key: SessionKey) = Unit

        override suspend fun dispose() = Unit

        private inner class TestSession(override val key: SessionKey) : Session {

            private val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
            override val state = MutableStateFlow(SessionState(SessionStatus.Idle, window))
            private val grant = PermissionOption("yes", "Grant", "allow_once")
            private val reject = PermissionOption("no", "Reject", "reject_once")
            private val persist = PermissionOption("never", "Never", "reject_always")
            private val choice = PendingPermission("one", "tool", "Question", listOf(grant, persist, reject))

            override fun dispatch(event: SessionEvent) {
                when (event) {
                    is SessionEvent.SendPrompt -> {
                        prompts.add(event.text)
                        val turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Running)
                        val permissions = if (prompts.size == 1) {
                            listOf(choice, choice, choice.copy(requestId = "two"))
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
