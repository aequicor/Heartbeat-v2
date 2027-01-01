package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.SessionUpdate
import com.agentclientprotocol.model.ToolCallId
import com.agentclientprotocol.model.ToolCallStatus
import com.agentclientprotocol.model.ToolKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

class AcpSearchTest {
    @Test
    fun searchReadsOnlyNamedQueryFields() {
        fun pattern(json: String, kind: ToolKind = ToolKind.SEARCH) = AcpTimeline().toolCall(
            SessionUpdate.ToolCall(ToolCallId("s"), "Search", kind, ToolCallStatus.COMPLETED,
                rawInput = Json.parseToJsonElement(json)),
        ).searchPattern

        assertEquals("dropdown", pattern("""{"query":"dropdown","extra":"private"}"""))
        assertEquals("one · two", pattern("""{"action":{"queries":["one","two"]}}"""))
        assertEquals("buttons", pattern("""{"search_query":[{"q":"buttons","extra":"private"}]}"""))
        assertNull(pattern("""{"query":"private"}""", ToolKind.EXECUTE))
    }
}
