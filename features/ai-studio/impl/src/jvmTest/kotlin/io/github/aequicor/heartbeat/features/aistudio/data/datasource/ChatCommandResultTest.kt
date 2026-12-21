package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry.StepStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class ChatCommandResultTest {

    private val answer = AgentMessage("answer", listOf(SessionContent.Text("Готово")))
    private val success = ToolCall(
        "build", "shell", ToolCallStatus.COMPLETED,
        output = listOf(ToolOutput.Command("BUILD SUCCESSFUL in 3s", "", 0)),
        kind = ToolCallKind.EXECUTE, command = "./gradlew build",
    )

    @Test
    fun aSuccessfulRetryDoesNotEraseAnEarlierFailureOrFailTheReply() {
        val diagnosis = "Cannot locate tasks that match ':desktopApp:compileKotlinJvm'"
        val error = success.copy(
            id = "missing", status = ToolCallStatus.FAILED,
            output = listOf(ToolOutput.Command("private file\n$diagnosis\nBUILD FAILED", "error: password=hidden", 1)),
        )
        val turn = listOf(error, answer.copy(id = "interim"), success, answer)
            .toChatTurn(ChatEngineTurn.Status.Completed)
        assertEquals(ChatEngineTurn.Status.Completed, turn.status)
        assertEquals("Готово", turn.text)
        assertEquals(listOf(StepStatus.Failed, StepStatus.Done), turn.steps.map { it.status })
        val failed = turn.steps.first().events.single()
        assertEquals(StepStatus.Failed, failed.status)
        assertTrue(diagnosis in failed.details)
        assertTrue("Код возврата 1" in failed.details)
        assertFalse("hidden" in failed.details || "private file" in failed.details)
        assertEquals("BUILD SUCCESSFUL in 3s\nКод возврата 0", turn.steps.last().events.single().details)
    }

    @Test
    fun aShellErrorBeforeASuccessfulCommandIsVisibleOnTheEventAndItsGroup() {
        val mixed = success.copy(
            id = "git", command = "git status; Write-Output ok",
            output = listOf(
                ToolOutput.Terminal("terminal-id"),
                ToolOutput.Command("git : Имя git не распознано как имя командлета\nok", "", 0),
            ),
        )
        val step = listOf(mixed, success, answer).toChatTurn(ChatEngineTurn.Status.Completed).steps.single()
        assertEquals(StepStatus.Failed, step.status)
        val event = step.events.first()
        assertEquals(StepStatus.Failed, event.status)
        assertEquals("В выводе есть ошибки", event.summary)
        assertTrue("не распознано" in event.details && "Код возврата 0" in event.details)
        assertFalse("terminal-id" in event.details)
        assertEquals(mixed.command, event.command)
        assertEquals(StepStatus.Done, step.events.last().status)
    }

    @Test
    fun theEndOfAReplyIsNotEvidenceThatAPendingCommandSucceeded() {
        for (status in listOf(ToolCallStatus.PENDING, ToolCallStatus.IN_PROGRESS)) {
            val open = success.copy(status = status, output = listOf())
            val running = listOf(open).toChatTurn(ChatEngineTurn.Status.Running).steps.single()
            assertEquals(StepStatus.Current, running.events.single().status)
            val closed = listOf(open, answer).toChatTurn(ChatEngineTurn.Status.Completed).steps.single()
            assertEquals(StepStatus.Stopped, closed.status)
            val event = closed.events.single()
            assertEquals(StepStatus.Stopped, event.status)
            assertEquals("Итог не получен", event.summary)
            assertEquals(running.events.single().id, event.id)
        }
    }

    @Test
    fun interruptAndMissingOutcomeRemainDistinct() {
        val control = ToolOutput.Command("\n\u0003\n", "", 1)
        val cancelled = success.copy(status = ToolCallStatus.CANCELLED, output = listOf(control))
        val stopped = listOf(cancelled, answer).toChatTurn(ChatEngineTurn.Status.Completed).steps.single()
        assertEquals(StepStatus.Stopped, stopped.status)
        val event = stopped.events.single()
        assertEquals(StepStatus.Stopped, event.status)
        assertEquals("Отменено через Ctrl+C", event.summary)
        assertEquals("Отменено через Ctrl+C\nКод возврата 1", event.details)
        val plain = cancelled.copy(output = listOf(control.copy(stdout = "Press Ctrl+C to stop")))
        val ordinary = listOf(plain).toChatTurn(ChatEngineTurn.Status.Stopped).steps.single().events.single()
        assertFalse("Ctrl+C" in ordinary.summary || "Ctrl+C" in ordinary.details)
    }

    @Test
    fun aPrivateCommandDoesNotLeakThroughTitleSummaryCommandOrOutput() {
        val script = "echo password=private_value"
        val sensitive = success.copy(
            title = script, command = script,
            output = listOf(ToolOutput.Command("error: token=private_value", "private_value", 0)),
        )
        val turn = listOf(sensitive).toChatTurn(ChatEngineTurn.Status.Completed)
        assertFalse("private_value" in turn.steps.toString())
        assertEquals("Код возврата 0", turn.steps.single().events.single().details)
    }
}
