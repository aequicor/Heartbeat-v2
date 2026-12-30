package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

internal class AgentToolCallWatchdogTest : AgentDataSourceFixture() {

    private companion object {
        val PollSeconds = ToolCallWatchdog.PollMillis.milliseconds
    }

    private val clock = TestClock()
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
            val bounded = build("gradlew test", timeoutMillis = 20 * MillisPerMinute)
            engine.running(bounded)
            tick(60)

            assertEquals(0, engine.cancellations)
            assertEquals(listOf(turn.text), engine.prompts)
            // Still running after the answer: the executor waits for the agent's own limit.
            engine.complete(turn)
            runCurrent()
            assertFalse(run.isCompleted)
            engine.finishBackground(bounded)
            tick(1)
            assertEquals("done", run.await().text)
            assertEquals(0, engine.cancellations)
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
}
