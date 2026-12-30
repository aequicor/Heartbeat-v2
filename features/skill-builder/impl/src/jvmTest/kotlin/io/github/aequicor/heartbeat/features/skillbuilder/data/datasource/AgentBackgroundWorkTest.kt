package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallLimits
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class AgentBackgroundWorkTest : AgentDataSourceFixture() {

    // The turn ended, but a background command still runs. An engine that starts a new turn when that
    // command finishes keeps working in the same session: the result is the state after all that work.
    @Test
    fun executorWaitsForBackgroundCommandsAndTheWorkTheyStart() {
        var edited = setOf<String>()
        withAgent(onEdited = { edited = it }) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            val build = build("gradlew assembleDebug")
            engine.running(build, part("a", "The build runs in the background."))
            engine.completeWith(turn, listOf())
            runCurrent()
            assertFalse(run.isCompleted)

            engine.finishBackground(build)
            runCurrent()
            assertFalse(run.isCompleted)

            val notification = SessionTimelineItem.UserMessage(
                "note", listOf(SessionContent.Text("<task-notification>done</task-notification>")),
            )
            engine.background(notification, edit("edit", "src/Test.kt"), part("b", "The test is written."))
            runCurrent()
            assertFalse(run.isCompleted)

            // Nothing changes during one poll: the session has finished.
            advanceTimeBy(ToolCallWatchdog.PollMillis)
            runCurrent()
            assertEquals("The test is written.", run.await().text)
            assertEquals(setOf("src/Test.kt"), edited)
        }
    }

    // The turn is over, so a command that outlives its limit cannot be stopped: the result is taken as is.
    @Test
    fun backgroundCommandThatOutlivesItsLimitEndsTheWaitWithTheCurrentResult() {
        var clock = 0L
        val watchdog = { ToolCallWatchdog(ToolCallLimits(commandMillis = MillisPerMinute)) { clock } }
        withAgent(watchdog = watchdog) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            val build = build("gradlew assembleDebug")
            engine.running(build, part("a", "The build runs in the background."))
            engine.completeWith(turn, listOf())
            repeat(4) {
                clock += ToolCallWatchdog.PollMillis * 1_000_000L
                advanceTimeBy(ToolCallWatchdog.PollMillis)
                runCurrent()
            }
            assertEquals("The build runs in the background.", run.await().text)
            assertTrue(engine.notices.any { "дольше 1 мин" in it.title }, engine.notices.joinToString { it.title })
        }
    }

    // A call bounded by the agent keeps its own limit after the answer.
    @Test
    fun backgroundCallBoundedByTheAgentEndsTheWaitAtItsOwnLimit() {
        var clock = 0L
        val watchdog = { ToolCallWatchdog(ToolCallLimits()) { clock } }
        withAgent(watchdog = watchdog) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            val bounded = build("gradlew test", timeoutMillis = MillisPerMinute)
            engine.running(bounded, part("a", "Waiting for the tests."))
            engine.completeWith(turn, listOf())
            repeat(4) {
                clock += ToolCallWatchdog.PollMillis * 1_000_000L
                advanceTimeBy(ToolCallWatchdog.PollMillis)
                runCurrent()
            }
            assertEquals("Waiting for the tests.", run.await().text)
            assertTrue(engine.notices.any { "дольше 1 мин" in it.title }, engine.notices.joinToString { it.title })
        }
    }

    // Nothing was left running with the answer: the turn ends without a quiet window.
    @Test
    fun executorWithoutBackgroundWorkIsNotDelayed() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.complete(engine.sent.receive())
        runCurrent()
        assertEquals("done", run.await().text)
        assertEquals(0L, currentTime)
    }

    @Test
    fun stoppingTheExecutorWhileBackgroundCommandsRunClosesTheSession() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.running(build("gradlew assembleDebug"), part("a", "Waiting for the build."))
        engine.completeWith(turn, listOf())
        runCurrent()
        run.cancelAndJoin()
        assertEquals(1, engine.closed)
    }

    // A request left with the answer keeps delivery uncertain, exactly as inside the turn.
    @Test
    fun requestLeftWithTheAnswerIsNotConfirmed() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val turn = engine.sent.receive()
        engine.running(build("gradlew test"))
        engine.completeWith(turn, listOf())
        val grant = PermissionOption("yes", "Grant", "allow_once")
        engine.requestPermission(PendingPermission("one", "tool", "Question", listOf(grant)))
        runCurrent()
        assertEquals("Доставка ответа не подтверждена. Запуск остановлен.", run.await().message)
    }
}
