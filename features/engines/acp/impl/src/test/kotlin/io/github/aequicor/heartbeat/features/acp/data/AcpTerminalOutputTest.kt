package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.ContentBlock
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolCallContent
import com.agentclientprotocol.model.ToolCallId
import com.agentclientprotocol.model.ToolCallStatus
import com.agentclientprotocol.model.ToolKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus as Status
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class AcpTerminalOutputTest {

    private val timeline = AcpTimeline()

    @Test
    fun interleavedCommandsKeepOneTranscriptAndTheirOwnExitCode() {
        start("a")
        start("b")
        val first = update("a", "BUILD ")
        update("b", "Task not found")
        update("a", "SUCCESSFUL")
        val failed = update("b", exit = 1, status = ToolCallStatus.FAILED)
        val success = update("a", exit = 0, status = ToolCallStatus.COMPLETED)
        assertEquals(ToolOutput.Command("BUILD ", "", null), first.commandOutput())
        assertEquals(ToolOutput.Command("Task not found", "", 1), failed.commandOutput())
        assertEquals(ToolOutput.Command("BUILD SUCCESSFUL", "", 0), success.commandOutput())
        assertEquals(Status.FAILED, failed.status)
        assertEquals(Status.COMPLETED, success.status)
        assertEquals(2, timeline.items.size)
    }

    @Test
    fun interruptIsDistinctFromAnOrdinaryFailureOrTextMention() {
        start("run")
        update("run", "\n\u0003\n")
        val result = update("run", exit = 1, status = ToolCallStatus.FAILED)
        assertEquals(Status.CANCELLED, result.status)
        assertEquals(1, result.commandOutput().exitCode)
        start("other")
        val ordinary = update("other", "Press Ctrl+C to stop", exit = 1, status = ToolCallStatus.FAILED)
        assertEquals(Status.FAILED, ordinary.status)
    }

    @Test
    fun terminalExitAndInterruptDoNotRequireASimultaneousToolStatus() {
        start("run")
        update("run", "\n\u0003\n")
        assertEquals(Status.CANCELLED, update("run", exit = 1).status)
        start("signal")
        val meta = buildJsonObject {
            putJsonObject("terminal_exit") {
                put("terminal_id", "signal")
                put("signal", "SIGINT")
            }
        }
        timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(ToolCallId("signal"), _meta = meta))
        assertEquals(Status.CANCELLED, update("signal", status = ToolCallStatus.FAILED).status)
        start("build")
        assertEquals(Status.FAILED, update("build", exit = 1).status)
    }

    @Test
    fun terminalIdentitySurvivesContentUpdatesAndDoesNotLeakIntoAnotherTerminal() {
        val id = ToolCallId("run")
        fun attach(terminal: String) = timeline.toolCallUpdate(
            SessionUpdate.ToolCallUpdate(id, content = listOf(ToolCallContent.Terminal(terminal))),
        )
        attach("one")
        update("run", "first", terminal = "one")
        val text = ToolCallContent.Content(ContentBlock.Text("notice"))
        timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(id, content = listOf(text)))
        val completed = update("run", exit = 0, terminal = "one")
        assertEquals(ToolOutput.Command("first", "", 0), completed.commandOutput())
        attach("two")
        val other = update("run", "second", exit = 1, terminal = "two")
        assertEquals(ToolOutput.Command("second", "", 1), other.commandOutput())
    }

    @Test
    fun contentAndStatusUpdatesPreserveTerminalMetadata() {
        start("build")
        update("build", "ok", exit = 0)
        val content = ToolCallContent.Content(ContentBlock.Text("log"))
        timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(ToolCallId("build"), content = listOf(content)))
        val row = update("build", status = ToolCallStatus.COMPLETED)
        assertEquals(ToolOutput.Command("ok", "", 0), row.commandOutput())
        assertTrue(row.output.first() is ToolOutput.Content)
    }

    @Test
    fun mismatchedOrMalformedDataDoesNotSupplyEvidence() {
        start("cmd")
        val invalid = update("cmd", "secret", exit = 0, terminal = "other")
        assertEquals(listOf<ToolOutput>(ToolOutput.Terminal("cmd")), invalid.output)
        val meta = buildJsonObject {
            put("terminal_output_delta", "opaque")
            putJsonObject("terminal_exit") {
                put("terminal_id", "cmd")
                put("exit_code", "0")
                put("data", "private")
            }
        }
        val row = timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(ToolCallId("cmd"), _meta = meta))
        assertTrue(row.output.filterIsInstance<ToolOutput.Command>().all { it.exitCode == null && it.stdout.isEmpty() })
    }

    @Test
    fun largeOutputKeepsTheFirstDiagnosticAndTheLastResultWithinABound() {
        start("cmd")
        update("cmd", "git : CommandNotFoundException\n")
        update("cmd", "x".repeat(90_000))
        val row = update("cmd", "\nBUILD FAILED", 1, ToolCallStatus.FAILED)
        val output = row.commandOutput().stdout
        assertTrue(output.length <= 64 * 1024)
        assertTrue(output.startsWith("git : CommandNotFoundException"))
        assertTrue(output.endsWith("\nBUILD FAILED"))
    }

    private fun start(id: String) = timeline.toolCall(
        SessionUpdate.ToolCall(
            ToolCallId(id), "shell", ToolKind.EXECUTE, ToolCallStatus.IN_PROGRESS,
            content = listOf(ToolCallContent.Terminal(id)),
        ),
    )

    private fun update(
        id: String,
        delta: String? = null,
        exit: Int? = null,
        status: ToolCallStatus? = null,
        terminal: String = id,
    ): ToolCall {
        val meta = buildJsonObject {
            if (delta != null) putJsonObject("terminal_output_delta") {
                put("terminal_id", terminal)
                put("data", delta)
            }
            if (exit != null) putJsonObject("terminal_exit") {
                put("terminal_id", terminal)
                put("exit_code", JsonPrimitive(exit))
            }
        }
        return timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(ToolCallId(id), status = status, _meta = meta))
    }

    private fun ToolCall.commandOutput() = output.filterIsInstance<ToolOutput.Command>().single()
}
