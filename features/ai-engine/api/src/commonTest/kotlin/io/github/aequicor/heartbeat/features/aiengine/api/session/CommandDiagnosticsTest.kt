package io.github.aequicor.heartbeat.features.aiengine.api.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CommandDiagnosticsTest {

    @Test
    fun sanitizedPowerShellErrorSurvivesALongSuccessfulCommand() {
        val reason = "git : Имя git не распознано как имя командлета"
        val output = "\u001B[31m$reason\u001B[0m\r\n" + "private contents\n".repeat(2_000) +
            "error: password=private\nBUILD SUCCESSFUL in 10s\n"
        val result = diagnostics(output, ToolCallStatus.COMPLETED, 0)
        assertEquals(0, result.exitCode)
        assertTrue(result.warning)
        assertEquals(listOf("BUILD SUCCESSFUL in 10s", reason), result.messages)
    }

    @Test
    fun interruptIsReportedSeparatelyFromTheExitAndTheDiagnosticText() {
        val stream = "Press Ctrl+C to stop\r\n\u0003\r\n"
        val pending = diagnostics(stream, ToolCallStatus.IN_PROGRESS, null)
        assertTrue(pending.interruptSent)
        assertFalse(pending.interrupted)
        assertTrue(pending.messages.isEmpty())
        val stopped = diagnostics(stream, ToolCallStatus.CANCELLED, 1)
        assertTrue(stopped.interrupted)
        assertEquals(1, stopped.exitCode)
        assertTrue(stopped.messages.isEmpty())
    }

    @Test
    fun messagesAreBoundedAndExcludeSecrets() {
        val output = (1..10).joinToString("\n") { "error: $it " + "word ".repeat(50) }
        val result = diagnostics("fatal: token=private\n$output", ToolCallStatus.FAILED, 1)
        assertEquals(4, result.messages.size)
        assertTrue(result.messages.all { it.length <= 190 && it.startsWith("error:") })
        assertEquals("[скрыто]", "\$env:DATA = 'private'".safeCommandLine())
        assertEquals("[скрыто]", "error: pass\u001B[31mword=private".safeCommandLine())
        assertEquals("error: ~/dir", "error: /home/user/dir".safeCommandLine())
        assertEquals("~\\dir", "C:\\Users\\user\\dir".safeCommandLine())
    }

    private fun diagnostics(text: String, state: ToolCallStatus, code: Int?): CommandDiagnostics =
        SessionTimelineItem.ToolCall(
            "id", "shell", state, listOf(ToolOutput.Command(text, "", code)), ToolCallKind.EXECUTE,
        ).commandDiagnostics()
}
