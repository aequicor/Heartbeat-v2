package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolCallWatchdogTest {

    private var now = 0L
    private var running = listOf<SessionTimelineItem.ToolCall>()
    private val limits = ToolCallLimits(commandMillis = 10 * Minute, toolMillis = 2 * Minute, interruptions = 3)
    private val watchdog = ToolCallWatchdog(limits) { now }

    @BeforeTest
    fun firstCheck() {
        // As in a turn, the first check only marks the start: no time has passed yet.
        assertNull(observe())
    }

    @Test
    fun commandIsStoppedAfterTenMinutesAndASearchAfterTwo() {
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "./gradlew assembleDebug"))
        assertNull(poll(39))
        val build = poll()
        assertEquals("./gradlew assembleDebug", build?.name)
        assertEquals(10 * Minute, build?.limitMillis)

        watchdog.restart()
        running = listOf(call("search", ToolCallKind.SEARCH, title = "Search for 'BellAnimation'"))
        assertNull(poll(7))
        assertEquals("Search for 'BellAnimation'", poll()?.name)
    }

    @Test
    fun aLimitSetByTheAgentIsRespected() {
        running = listOf(
            call("build", ToolCallKind.EXECUTE, command = "sleep 1000", timeoutMillis = 30 * Second),
            call("search", ToolCallKind.SEARCH, timeoutMillis = 10_000),
        )

        assertNull(poll(24 * TicksPerMinute))
        assertFalse(watchdog.exhausted)
    }

    @Test
    fun unknownAndWaitingToolsGetTheCommandLimitNotTheShortOne() {
        running = listOf(call("job", ToolCallKind.OTHER, title = "job_output"), call("read", null))

        assertNull(poll(2 * TicksPerMinute))
        assertNull(poll(8 * TicksPerMinute - 1))
        val expired = poll()
        assertEquals("job_output", expired?.name)
        assertEquals(10 * Minute, expired?.limitMillis)
    }

    @Test
    fun thinkingIsNeverStopped() {
        running = listOf(call("think", ToolCallKind.THINK), call("marker", ToolCallKind.OTHER, title = "thinking"))

        assertNull(poll(12 * TicksPerMinute))
    }

    @Test
    fun computerSleepIsNotCounted() {
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "./gradlew assembleDebug"))
        assertNull(poll(39))

        // The computer sleeps: the next poll comes back two hours later.
        now += 2 * 60 * Minute * NanosPerMilli
        assertNull(poll())
        assertEquals(10 * Minute, poll()?.limitMillis)
    }

    @Test
    fun aShortStallCountsAsWorkButALongOneDoesNot() {
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "npm test"))
        repeat(4) {
            now += 50 * Second * NanosPerMilli
            assertNull(observe())
        }
        now += 215 * Second * NanosPerMilli
        assertNull(observe())

        // The four stalls of 50 seconds counted, the gap of 215 seconds did not: 400 seconds remain.
        assertNull(poll(26))
        assertNotNull(poll())
    }

    @Test
    fun timeIsNotCountedWhileTheAgentWaitsForTheOperatorOrASubagent() {
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "pytest"))

        assertNull(poll(30 * TicksPerMinute, held = true))
        assertNull(poll(39))
        assertNotNull(poll())
    }

    @Test
    fun aCallAnnouncedBehindARunningOneStartsCountingWhenItRuns() {
        val search = call("search", ToolCallKind.SEARCH, status = ToolCallStatus.PENDING)
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "gradle test"), search)
        assertNull(poll(9 * TicksPerMinute))

        running = listOf(search.copy(status = ToolCallStatus.IN_PROGRESS))
        assertNull(poll(7))
        assertEquals(2 * Minute, poll()?.limitMillis)
    }

    @Test
    fun anAnnouncedCallStuckWithoutAnyRequestIsStopped() {
        running = listOf(call("search", ToolCallKind.SEARCH, status = ToolCallStatus.PENDING))

        assertNull(poll(7))
        assertEquals("search", poll()?.name)
    }

    @Test
    fun eachInterruptionIsReportedOnceAndTheBudgetIsThreePerRequest() {
        running = listOf(call("build", ToolCallKind.EXECUTE, command = "gradle test"))
        repeat(limits.interruptions) { used ->
            assertNotNull(poll(10 * TicksPerMinute))
            assertTrue(watchdog.interrupt())
            assertEquals(used == limits.interruptions - 1, watchdog.exhausted)
            // The turn is being stopped: the same call is not reported again.
            assertNull(poll(10))
            watchdog.restart()
        }
        assertNotNull(poll(10 * TicksPerMinute))
        assertFalse(watchdog.interrupt())
    }

    @Test
    fun aFinishedCallTakesNoTimeIntoTheNextOne() {
        running = listOf(call("first", ToolCallKind.SEARCH))
        assertNull(poll(7))

        running = listOf(call("second", ToolCallKind.SEARCH))
        assertNull(poll(7))
        assertEquals("second", poll()?.name)
    }

    private fun observe(held: Boolean = false) = watchdog.observe(state(running), held)

    /** Polls the silent turn [count] times, 15 seconds apart, and returns what the last poll reported. */
    private fun poll(count: Int = 1, held: Boolean = false): ToolCallWatchdog.Expired? {
        var expired: ToolCallWatchdog.Expired? = null
        repeat(count) {
            now += PollMillis * NanosPerMilli
            expired = observe(held)
        }
        return expired
    }

    private fun state(calls: List<SessionTimelineItem.ToolCall>) = SessionState(
        SessionStatus.Running, MessageWindow(calls, MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY),
    )

    private fun call(
        id: String,
        kind: ToolCallKind?,
        status: ToolCallStatus = ToolCallStatus.IN_PROGRESS,
        title: String = id,
        command: String? = null,
        timeoutMillis: Long? = null,
    ) = SessionTimelineItem.ToolCall(id, title, status, kind = kind, command = command, timeoutMillis = timeoutMillis)

    private companion object {
        const val MillisPerSecond = 1_000L
        const val NanosPerMilli = 1_000_000L
        const val Second = MillisPerSecond
        const val Minute = 60 * Second
        const val PollMillis = ToolCallWatchdog.PollMillis
        const val TicksPerMinute = 4
    }
}
