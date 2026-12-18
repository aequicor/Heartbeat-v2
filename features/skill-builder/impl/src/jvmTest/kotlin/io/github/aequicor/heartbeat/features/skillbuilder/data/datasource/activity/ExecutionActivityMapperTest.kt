package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.AgentMessage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExecutionActivityMapperTest {

    @Test
    fun skipsReasoningMarkersButKeepsCommandsAndToolDiagnostics() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", "Оценка", "/project", { false }, rows::add)
        val marker = ToolCall("a", "thinking", ToolCallStatus.FAILED)
        val items = listOf(
            marker,
            marker.copy(id = "b", kind = ToolCallKind.THINK),
            marker.copy(id = "c", kind = ToolCallKind.OTHER, title = " Thinking "),
        )
        val window = MessageWindow(items, MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window)
        mapper.observe(state, listOf())
        assertTrue(rows.isEmpty())

        val actions = listOf(
            marker.copy(kind = ToolCallKind.EXECUTE, command = "thinking"),
            marker.copy(id = "d", output = listOf(ToolOutput.Command("", "error: test", 1))),
            marker.copy(id = "e", title = "thinking helper"),
        )
        mapper.finish(state.copy(messages = window.copy(items = actions)), "done")
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.status == "failed" })
        assertTrue(rows.any { "error: test" in it.detail })
    }

    @Test
    fun keepsEvaluatorReasoningAndStructuredFinalOutput() {
        val rows = mutableListOf<Activity>()
        val mapper = ExecutionActivityMapper("run", "Оценка", "/project", { false }, rows::add)
        val reasoning = AgentMessage(
            "reason", listOf(SessionContent.Text("Проверяю критерий 1")), reasoning = true,
        )
        val output = AgentMessage(
            "reply", listOf(SessionContent.Text("""{"rows":[{"criterion":1}]}""")),
        )
        val window = MessageWindow(listOf(reasoning, output), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        val state = SessionState(SessionStatus.Running, window)

        mapper.observe(state, listOf())

        assertTrue(rows.any { it.kind == "reasoning" && it.title.contains("Проверяю критерий 1") })
        assertTrue(rows.any { it.kind == "message" && """{"rows":[{"criterion":1}]}""" == it.title })
    }
}
