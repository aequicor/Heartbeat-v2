package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity.isReasoningMarker

/**
 * Finds a tool call that runs longer than the agent's own limit allows, so that the master stops the
 * turn and asks the same session to continue.
 *
 * Time counts only while the process runs. A gap between two checks too long for the polling interval
 * means that the computer slept or the process was frozen, and such a gap is added to no call.
 */
internal class ToolCallWatchdog(
    private val limits: ToolCallLimits = ToolCallLimits(),
    private val nanos: () -> Long = System::nanoTime,
) {

    /** A running call that reached its limit. */
    class Expired(val call: SessionTimelineItem.ToolCall, val limitMillis: Long) {
        /** The command or the tool name, short enough for the journal. */
        val name: String get() = (call.command ?: call.title).trim().take(NameLimit).ifBlank { "инструмент" }
    }

    private class Timer(var nanos: Long = 0)

    private val timers = mutableMapOf<String, Timer>()
    private var last: Long? = null
    private var stopped = 0
    private var awaited = false

    /** True once the last allowed interruption was ordered: the next expired call stops the stage. */
    val exhausted: Boolean get() = stopped >= limits.interruptions

    val interruptions: Int get() = limits.interruptions

    /**
     * Returns the first expired call, once per turn, or null.
     *
     * @param held the agent waits for the operator or for a running subagent, so a call is not stuck.
     * @param ownLimits a call bounded by the agent is left to that limit instead of being ignored.
     */
    fun observe(state: SessionState, held: Boolean, ownLimits: Boolean = false): Expired? {
        val now = nanos()
        val elapsed = last?.let { (now - it).coerceAtLeast(0) } ?: 0L
        last = now
        val step = if (held || elapsed > FreezeNanos) 0L else elapsed
        val calls = active(state)
        timers.keys.retainAll(calls.map { it.id }.toSet())
        return if (awaited) null else firstExpired(calls, step, ownLimits)
    }

    private fun firstExpired(
        calls: List<SessionTimelineItem.ToolCall>,
        step: Long,
        ownLimits: Boolean,
    ): Expired? {
        for (call in calls) {
            val limit = call.limitMillis() ?: call.timeoutMillis?.takeIf { ownLimits } ?: continue
            val timer = timers.getOrPut(call.id) { Timer() }
            timer.nanos += step
            if (timer.nanos >= limit * NanosPerMilli) {
                awaited = true
                return Expired(call, limit)
            }
        }
        return null
    }

    /** Counts the interruption that is being ordered. Returns false when the budget is spent. */
    fun interrupt(): Boolean {
        if (exhausted) return false
        stopped++
        return true
    }

    /** A new turn starts after an interruption: every call gets its full time again. */
    fun restart() {
        timers.clear()
        awaited = false
    }

    /** Calls whose time counts now: running ones, or the announced ones when nothing else runs. */
    private fun active(state: SessionState): List<SessionTimelineItem.ToolCall> {
        val calls = state.messages.items.filterIsInstance<SessionTimelineItem.ToolCall>().filterNot {
            it.isReasoningMarker()
        }
        val running = calls.filter { it.status == ToolCallStatus.IN_PROGRESS }
        return running.ifEmpty { calls.filter { it.status == ToolCallStatus.PENDING } }
    }

    private fun SessionTimelineItem.ToolCall.limitMillis(): Long? = when {
        // The agent bounded the call itself: its own limit applies and the master does not add one.
        timeoutMillis != null -> null
        kind == ToolCallKind.THINK -> null
        kind == ToolCallKind.EXECUTE || !command.isNullOrBlank() -> limits.commandMillis
        // An unknown tool may wait for a background job or for another agent, which takes as long as a command.
        kind == null || kind == ToolCallKind.OTHER -> limits.commandMillis
        else -> limits.toolMillis
    }

    companion object {
        /** How often a silent turn is checked. */
        const val PollMillis = 15_000L
        private const val NameLimit = 60
        private const val NanosPerMilli = 1_000_000L
        /** Several polling intervals at once: the process did not run between the two checks. */
        private const val FreezeNanos = 4L * PollMillis * NanosPerMilli
    }
}
