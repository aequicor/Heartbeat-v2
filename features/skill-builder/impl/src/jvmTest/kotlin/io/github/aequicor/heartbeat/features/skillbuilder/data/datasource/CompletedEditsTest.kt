package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CompletedEditsTest {

    private val edits = mutableListOf<Set<String>>()
    private val observer = AgentDataSourceImpl.CompletedEdits(Path.of(".").toAbsolutePath().normalize()) {
        edits.add(it)
    }

    @Test
    fun unstructuredToolTextDoesNotClaimFileOwnership() = runBlocking {
        val command = ToolCall(
            id = "c", title = "echo hi > invented.kt", status = ToolCallStatus.COMPLETED,
            command = "echo value > incidental.kt", kind = ToolCallKind.EXECUTE,
        )
        observe(command, command.copy(id = "e", kind = ToolCallKind.EDIT, inputPath = "not-confirmed.kt"))
        assertTrue(edits.isEmpty())
    }

    @Test
    fun typedDiffAndLocationsAreCollectedOnceOnlyOnCompletion() = runBlocking {
        val edit = ToolCall(
            id = "e", title = "edit", kind = ToolCallKind.EDIT, paths = listOf("path.kt"),
            status = ToolCallStatus.IN_PROGRESS, output = listOf(ToolOutput.Diff("from-diff.kt", "", "text")),
        )
        observe(edit)
        assertTrue(edits.isEmpty())
        val done = edit.copy(status = ToolCallStatus.COMPLETED, paths = listOf(), output = listOf())
        observe(done)
        observe(done)
        observe(edit.copy(id = "cancelled", status = ToolCallStatus.CANCELLED))
        assertEquals(listOf(setOf("path.kt", "from-diff.kt")), edits)
    }

    private suspend fun observe(vararg tools: ToolCall) {
        val messages = MessageWindow(tools.toList(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
        observer.observe(SessionState(SessionStatus.Idle, messages))
    }
}
