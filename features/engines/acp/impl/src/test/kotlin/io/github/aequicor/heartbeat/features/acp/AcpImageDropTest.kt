package io.github.aequicor.heartbeat.features.acp

import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.acp.data.datasource.AcpAgentDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

internal class AcpImageDropTest {
    private object Key : AiEngineKey {
        override val id = "test-acp-images"
        override val name = "Test ACP images agent"
        override val description = "Agent that reports dropped images"
        override val connection = AiEngineConnection.ACP
    }

    private val directory = Path.of("").toAbsolutePath()

    @Test
    fun replyWithPlaceholderMarkerRejectsCompletedTurn() = withImagesAgent { engine ->
        val session = engine.getOrCreateSession(SessionConfig(directory.toString()))
        session.dispatch(
            SessionEvent.SendPrompt(
                "marker", turnId = "turn-1",
                promptFiles = listOf(PromptFile.Image("image/png", "aGVsbG8=")),
            ),
        )
        val rejected = session.state.first { it.turn?.status == SessionTurn.Status.Rejected }
        assertEquals(SessionTurn.Failure.ImageDroppedInSession, rejected.turn?.failure)
    }

    @Test
    fun replyWithoutMarkerCompletesTurn() = withImagesAgent { engine ->
        val session = engine.getOrCreateSession(SessionConfig(directory.toString()))
        session.dispatch(
            SessionEvent.SendPrompt(
                "plain", turnId = "turn-1",
                promptFiles = listOf(PromptFile.Image("image/png", "aGVsbG8=")),
            ),
        )
        val completed = session.state.first { it.turn?.status == SessionTurn.Status.Completed }
        assertEquals(null, completed.turn?.failure)
    }

    private fun withImagesAgent(
        test: suspend CoroutineScope.(AiEngine) -> Unit,
    ) = runBlocking {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = checkNotNull(System.getProperty("heartbeat.acp.test.classpath"))
        val command = listOf(java, "-cp", classpath, AcpTestAgent::class.java.name, "images")
        val dataSource = AcpAgentDataSource(AppCoroutineScope(this), directory.toString())
        val engine = dataSource.provider(Key, command) { null }.create()
        try {
            withTimeout(20.seconds) {
                engine.dispatch(AiEngineEvent.Connect)
                val connected = engine.state.first { it == AiEngineState.Ready || it is AiEngineState.Failed }
                assertEquals(AiEngineState.Ready, connected)
                test(engine)
            }
        } finally {
            engine.dispose()
            assertTrue(engine.sessions.value.isEmpty())
        }
    }
}
