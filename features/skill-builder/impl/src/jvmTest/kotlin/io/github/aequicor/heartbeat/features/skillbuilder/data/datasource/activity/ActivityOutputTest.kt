package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ActivityOutputTest {

    @Test
    fun errorBeforeLongFileReadSurvivesZeroExitWithoutShowingFileContents() {
        val reason = """git : Имя "git" не распознано как имя командлета"""
        val body = "private file contents\r\n".repeat(1200)
        val output = "$reason\r\n+ FullyQualifiedErrorId : CommandNotFoundException\r\n$body"
        val event = command("git status; Get-Content Demo.kt", output, 0, ToolCallStatus.COMPLETED)
        assertEquals("В выводе есть ошибки", event.title)
        assertEquals("", event.status)
        assertTrue("Код выхода · 0" in event.detail)
        assertTrue(reason in event.detail)
        assertFalse("private file contents" in event.detail)
    }

    @Test
    fun powerShellSevenDiagnosticAfterTheSourceLineIsVisibleEvenOnExitZero() {
        val script = "Get-HbMissingCommand73; Write-Output 'HB_MIXED_OK'"
        for (reason in listOf(
            "The term 'Get-HbMissingCommand73' is not recognized as a name of a cmdlet, function, " +
                "script file, or executable program.",
            "Имя 'Get-HbMissingCommand73' не распознано как имя командлета, функции или файла сценария.",
        )) {
            val output = "Get-HbMissingCommand73: \r\nLine |\r\n   2 |  $script\r\n" +
                "     |  ~~~~~~~~~~~~~~~~~~~~~~\r\n     | $reason\r\nHB_MIXED_OK\r\n"
            val event = command(script, output, 0, ToolCallStatus.COMPLETED)
            assertEquals("В выводе есть ошибки", event.title)
            assertEquals("", event.status)
            assertTrue("Код выхода · 0" in event.detail)
            assertTrue(event.detail.endsWith(reason))
            assertFalse("~~~" in event.detail)
        }
    }

    @Test
    fun ordinaryOutputAndHiddenDataAreNotCopiedToTheActivity() {
        val output = "CommandNotFoundException is a class\nPress Ctrl+C to exit\nerror: password=confidential\n"
        val event = command("Get-Content notes.txt", output, 0, ToolCallStatus.COMPLETED)
        assertEquals("done", event.status)
        assertEquals("$ Get-Content notes.txt\nКод выхода · 0", event.detail)
    }

    @Test
    fun ctrlCRequiresBothCancellationAndAnIsolatedControlCharacter() {
        val pending = command("./gradlew run", "\n\u0003\n", null, ToolCallStatus.IN_PROGRESS)
        assertEquals("running", pending.status)
        assertTrue("Передано Ctrl+C" in pending.detail)
        val event = command("./gradlew run", "> Task :run\r\n\u0003\r\n", 1, ToolCallStatus.CANCELLED)
        assertEquals("cancelled", event.status)
        assertTrue("Ctrl+C" in event.title)
        assertTrue("Ctrl+C" in event.detail)
        assertFalse('\u0003' in event.detail)

        for (plain in listOf("Ctrl+C", "x\u0003y")) {
            val cancelled = command("./gradlew run", plain, 1, ToolCallStatus.CANCELLED)
            assertFalse("Ctrl+C" in cancelled.title || "Ctrl+C" in cancelled.detail)
        }
        assertEquals("done", command("test", "\n\u0003\n", 0, ToolCallStatus.COMPLETED).status)
    }

    @Test
    fun gradleFailureKeepsTheSpecificCauseLastEvenWhenTheLogIsLong() {
        val cause = "Cannot locate tasks that match ':desktopApp:compileKotlinJvm' as task 'compileKotlinJvm' " +
            "not found in project ':desktopApp'. Some candidates are: 'compileKotlin'."
        val output = "FAILURE: Build failed with an exception.\nTask not found\n$cause\n" +
            "debug text\n".repeat(2000) + "BUILD FAILED in 52s\n"
        val event = command("./gradlew :desktopApp:compileKotlinJvm", output, 1, ToolCallStatus.FAILED)
        assertEquals("failed", event.status)
        assertTrue("Task not found" in event.detail)
        assertTrue("BUILD FAILED in 52s" in event.detail)
        assertTrue(event.detail.endsWith(cause))
        assertFalse("debug text" in event.detail)
    }

    private fun command(name: String, output: String, exit: Int?, status: ToolCallStatus) =
        ToolCall(
            "cmd", name, status, kind = ToolCallKind.EXECUTE,
            output = listOf(ToolOutput.Command(output, "", exit)),
        ).activity(null, "/project", "Исполнение")
}
