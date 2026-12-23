package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolCallId
import com.agentclientprotocol.model.ToolCallStatus
import com.agentclientprotocol.model.ToolKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class AcpToolTimeoutTest {

    private val id = ToolCallId("shell")
    private val timeline = AcpTimeline()

    @Test
    fun limitIsReadFromAnyTimeoutFieldInEitherUnit() {
        fun limit(input: JsonObject): Long? = timeline.toolCall(
            SessionUpdate.ToolCall(id, "bash", ToolKind.EXECUTE, ToolCallStatus.IN_PROGRESS, rawInput = input),
        ).timeoutMillis

        assertEquals(300_000, limit(buildJsonObject { put("command", "gradlew build"); put("timeout", 300) }))
        assertEquals(300_000, limit(buildJsonObject { put("timeout", 300_000) }))
        assertEquals(300_000, limit(buildJsonObject { put("timeout_ms", 300_000) }))
        assertEquals(300_000, limit(buildJsonObject { put("timeoutSeconds", 300) }))
        assertEquals(300_000, limit(buildJsonObject { put("timeout", "300000") }))
        assertNull(limit(buildJsonObject { put("command", "gradlew build") }))
        assertNull(limit(buildJsonObject { put("timeout", "until the build ends") }))
        // A zero or negative limit bounds nothing, so it does not count as the agent's own limit.
        assertNull(limit(buildJsonObject { put("timeout", 0) }))
        assertNull(limit(buildJsonObject { put("timeout", -1) }))
    }

    @Test
    fun aPartialUpdateKeepsTheLimitAndANewInputReplacesIt() {
        val call = SessionUpdate.ToolCall(
            id, "bash", ToolKind.EXECUTE, ToolCallStatus.IN_PROGRESS,
            rawInput = buildJsonObject { put("command", "gradlew build"); put("timeout", 600) },
        )
        assertEquals(600_000, timeline.toolCall(call).timeoutMillis)
        val update = SessionUpdate.ToolCallUpdate(id, status = ToolCallStatus.COMPLETED)
        assertEquals(600_000, timeline.toolCallUpdate(update).timeoutMillis)

        val replaced = call.copy(rawInput = buildJsonObject { put("timeout_ms", 90_000) })
        assertEquals(90_000, timeline.toolCall(replaced).timeoutMillis)
        val removed = call.copy(rawInput = buildJsonObject { put("command", "dir") })
        assertNull(timeline.toolCall(removed).timeoutMillis)
    }

    @Test
    fun aLimitNestedInAnOptionsObjectIsNotGuessed() {
        val row = timeline.toolCall(
            SessionUpdate.ToolCall(id, "run", ToolKind.EXECUTE, ToolCallStatus.PENDING, rawInput = buildJsonObject {
                putJsonObject("options") { put("timeout", 120) }
            }),
        )

        assertNull(row.timeoutMillis)
    }
}
