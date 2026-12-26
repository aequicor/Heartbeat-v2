package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.evidence

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompilationEvidenceTest {

    private val evidence = CompilationEvidence()
    private val shared = ":shared:compileKotlinJvm"
    private val desktop = ":desktopApp:test"
    private val error = "e: file:///shared/DetailTemplate.kt:47:22 Unresolved reference 'fillMaxWidth'."
    private val failure = "$error\r\nExecution failed for task '$shared' (registered in build file 'shared.gradle')."

    @Test
    fun successfulRetryResolvesTheDependencyNamedByTheEarlierFailure() {
        build(shared, error, 1)
        build(desktop, failure, 1)
        assertEquals(CompilationEvidence.Verdict.Failed, evidence.verdict)
        build(desktop, "BUILD SUCCESSFUL in 51s")
        assertEquals(CompilationEvidence.Verdict.Passed, evidence.verdict)
        assertNull(evidence.diagnostic)
    }

    @Test
    fun successfulTaskInTheTranscriptConfirmsRecoveryWithoutAnEarlierTestRun() {
        build(shared, error, 1)
        build(desktop, "> Task $shared UP-TO-DATE\r\nBUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Passed, evidence.verdict)
        assertNull(evidence.diagnostic)
    }

    @Test
    fun unrelatedFailureSurvivesAConfirmedRetry() {
        val other = "e: file:///other/Api.kt:2:3 Unresolved reference 'Api'."
        build(":other:compileKotlinJvm", other, 1)
        build(shared, error, 1)
        build(desktop, "> Task $shared FAILED\n$error", 1)
        build(desktop, "BUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Failed, evidence.verdict)
        assertEquals(other, evidence.diagnostic)
        build(":other:compileKotlinJvm", "BUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Passed, evidence.verdict)
    }

    @Test
    fun skippedOrUnrelatedTasksCannotConfirmCompilation() {
        build(shared, error, 1)
        build(desktop, "> Task $shared SKIPPED\nBUILD SUCCESSFUL")
        build(":other:test", "BUILD SUCCESSFUL")
        build(desktop, failure, 1)
        build("$desktop -x $shared", "BUILD SUCCESSFUL")
        build(desktop, "BUILD FAILED", 1)
        assertEquals(CompilationEvidence.Verdict.Failed, evidence.verdict)
        assertEquals(error, evidence.diagnostic)
    }

    @Test
    fun skippedDependencyOnRetryIsNotEvidenceOfRecovery() {
        build(desktop, failure, 1)
        build(desktop, "> Task $shared SKIPPED\nBUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Failed, evidence.verdict)
        build(shared, "BUILD SUCCESSFUL")
        assertNull(evidence.diagnostic)
    }

    @Test
    fun aDifferentTaskInTheSameModuleDoesNotClearTheFailure() {
        build(desktop, failure, 1)
        build(":desktopApp:compileTestKotlin", "BUILD SUCCESSFUL")
        build(":shared:compileKotlinJs", "BUILD SUCCESSFUL")
        assertEquals(error, evidence.diagnostic)
        build(":other:test", "> Task $shared FROM-CACHE\nBUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Passed, evidence.verdict)
    }

    @Test
    fun aFailedTaskLineCanLinkAnExistingErrorButCannotCreateOne() {
        val summary = "> Task $shared FAILED\nBUILD FAILED"
        build(desktop, summary, 1)
        assertEquals(CompilationEvidence.Verdict.Unknown, evidence.verdict)
        build(shared, error, 1)
        build(desktop, summary, 1)
        build(desktop, "BUILD SUCCESSFUL")
        assertEquals(CompilationEvidence.Verdict.Passed, evidence.verdict)
    }

    private var sequence = 0

    private fun build(task: String, output: String, exit: Int = 0) {
        val tool = ToolCall(
            id = (++sequence).toString(),
            title = ".\\gradlew.bat $task --console=plain",
            status = if (exit == 0) ToolCallStatus.COMPLETED else ToolCallStatus.FAILED,
            kind = ToolCallKind.EXECUTE,
            output = listOf(ToolOutput.Command(output, "", exit)),
        )
        val messages = MessageWindow(listOf(tool), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        evidence.observe(SessionState(SessionStatus.Idle, messages))
    }
}
