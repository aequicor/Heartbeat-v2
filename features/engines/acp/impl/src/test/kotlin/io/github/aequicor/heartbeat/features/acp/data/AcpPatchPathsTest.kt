package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.ContentBlock
import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolCallContent
import com.agentclientprotocol.model.ToolCallId
import com.agentclientprotocol.model.ToolCallLocation
import com.agentclientprotocol.model.ToolCallStatus
import com.agentclientprotocol.model.ToolKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus as EngineToolStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class AcpPatchPathsTest {

    private val id = ToolCallId("tool")
    private val timeline = AcpTimeline()

    @Test
    fun patchAndReceiptTextDoNotIdentifyFilesOrCreateDiffs() {
        val receipt = "The file src/App.kt has been updated successfully."
        val row = timeline.toolCall(
            SessionUpdate.ToolCall(
                id, "Edit", ToolKind.OTHER, ToolCallStatus.COMPLETED,
                content = listOf(ToolCallContent.Content(ContentBlock.Text(receipt))),
                rawInput = buildJsonObject {
                    put("file_path", "src/App.kt")
                    put("old_string", "a")
                    put("new_string", "b")
                    put("patch", "*** Begin Patch\n*** Update File: src/App.kt\n*** End Patch")
                },
            ),
        )
        assertEquals(ToolCallKind.OTHER, row.kind)
        assertEquals(ToolOutput.Content(SessionContent.Text(receipt)), row.output.single())
        assertNull(row.inputPath)
        assertTrue(row.paths.isEmpty())
    }

    @Test
    fun explicitDiffAndLocationsSurviveStatusOnlyUpdates() {
        timeline.toolCall(
            SessionUpdate.ToolCall(
                id, "Renamed tool", ToolKind.EDIT,
                content = listOf(ToolCallContent.Diff("src/A.kt", "new", "old")),
                locations = listOf(ToolCallLocation("src/A.kt"), ToolCallLocation("src/B.kt")),
                rawInput = buildJsonObject { put("path", "not-an-edit.kt") },
            ),
        )
        val row = timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(id, status = ToolCallStatus.COMPLETED))
        assertEquals(ToolCallKind.EDIT, row.kind)
        assertEquals(ToolOutput.Diff("src/A.kt", "old", "new"), row.output.single())
        assertEquals(listOf("src/A.kt", "src/B.kt"), row.paths)
        assertNull(row.inputPath)
        assertTrue(timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(id, locations = listOf())).paths.isEmpty())
    }

    @Test
    fun titleAndPathHintsCannotCreateAnImageOrACommand() {
        val transcript = "text\n[stderr]\nwarning\n[exit code: 17]"
        val row = timeline.toolCall(
            SessionUpdate.ToolCall(
                id, "Bash", status = ToolCallStatus.COMPLETED,
                content = listOf(ToolCallContent.Content(ContentBlock.Text(transcript))),
            ),
        )
        assertNull(row.kind)
        assertEquals(ToolOutput.Content(SessionContent.Text(transcript)), row.output.single())
        val image = timeline.toolCall(
            SessionUpdate.ToolCall(
                ToolCallId("image"), "Image generation", status = ToolCallStatus.COMPLETED,
                rawOutput = buildJsonObject { put("savedPath", "/tmp/preview.png") },
            ),
        )
        assertTrue(image.output.isEmpty())
    }

    @Test
    fun opaqueRawOutputCannotAssertExitStatusOrExposeAdditionalFields() {
        val structured = buildJsonObject {
            put("stdout", "data")
            put("stderr", "diagnostic")
            put("exitCode", 0)
            put("private", "not for display")
            putJsonObject("exitStatus") { put("exitCode", 0) }
        }
        val call = SessionUpdate.ToolCall(id, "custom", ToolKind.EXECUTE, ToolCallStatus.FAILED, rawOutput = structured)
        val row = timeline.toolCall(call)
        assertTrue(row.output.isEmpty())
        assertEquals(EngineToolStatus.FAILED, row.status)
        val raw = timeline.toolCallUpdate(SessionUpdate.ToolCallUpdate(id, rawOutput = JsonPrimitive("raw")))
        assertTrue(raw.output.isEmpty())
    }

    @Test
    fun terminalAndImageBlocksRemainTyped() {
        val typed = timeline.toolCallUpdate(
            SessionUpdate.ToolCallUpdate(
                id, content = listOf(
                    ToolCallContent.Terminal("tty"),
                    ToolCallContent.Content(ContentBlock.Image("aGVsbG8=", "image/png")),
                ),
            ),
        )
        assertEquals(ToolOutput.Terminal("tty"), typed.output.first())
        val picture = (typed.output.last() as ToolOutput.Content).value as SessionContent.Artifact
        assertEquals("image/png", picture.mimeType)
    }
}
