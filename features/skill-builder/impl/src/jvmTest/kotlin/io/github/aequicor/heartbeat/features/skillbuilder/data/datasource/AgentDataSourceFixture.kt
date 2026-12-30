package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft.DraftEngineLease
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.replyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallLimits
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A scripted engine behind [AgentDataSourceImpl] in a temporary database, asked inside a test scope. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal open class AgentDataSourceFixture {

    companion object {
        const val MillisPerMinute = 60_000L
    }

    /** Ten minutes per command, two minutes per tool and three interruptions. */
    protected val limits = ToolCallLimits(
        commandMillis = 10 * MillisPerMinute, toolMillis = 2 * MillisPerMinute, interruptions = 3,
    )

    protected fun build(command: String, timeoutMillis: Long? = null) = SessionTimelineItem.ToolCall(
        "build-$command", "bash", ToolCallStatus.IN_PROGRESS,
        kind = ToolCallKind.EXECUTE, command = command, timeoutMillis = timeoutMillis,
    )

    protected fun part(id: String, text: String) =
        SessionTimelineItem.AgentMessage(id, listOf(SessionContent.Text(text)))

    protected fun edit(id: String, vararg paths: String) = SessionTimelineItem.ToolCall(
        id, "Edited a file", ToolCallStatus.COMPLETED, kind = ToolCallKind.EDIT, paths = paths.toList(),
    )

    protected fun splitReply(format: Format, json: String) = withAgent(format = format) { engine, ask ->
        val run = async { ask() }
        val parts = json.chunked(7).mapIndexed { id, text ->
            SessionTimelineItem.AgentMessage("part-$id", listOf(SessionContent.Text(text)))
        }
        engine.completeWith(engine.sent.receive(), parts)
        runCurrent()
        assertEquals(1, engine.prompts.size)
        assertEquals(json, run.await().text)
    }

    /** [phase] selects the prompt: `Гипотезы` and `Оценка` render the experiment, the rest is execution. */
    protected fun withAgent(
        hasChanges: (suspend () -> Boolean)? = null,
        watchdog: () -> ToolCallWatchdog = { ToolCallWatchdog() },
        phase: String = "Исполнение",
        format: Format = Format.Text,
        onEdited: suspend (Set<String>) -> Unit = {},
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
                    "Оценка" -> input.copy(prompt = "Original").render(PromptStage.Evaluation).let {
                        if (format == Format.Regressions) it.copy(format = format) else it
                    }
                    else -> PromptMessage("ORIGINAL_USER_PROMPT", "", format = format)
                }
                suspend fun send() = agent.ask(
                    input, folder.toString(), phase, message, onEdited = onEdited, hasExecutionChanges = hasChanges,
                )
                if (phase == AgentDataSource.AssistantPhase) {
                    DraftEngineLease.use(analysisDirectory = folder.toString()) { send() }
                } else send()
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }
}
