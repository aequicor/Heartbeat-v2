package io.github.aequicor.heartbeat.features.mcp.data.protocol

import io.modelcontextprotocol.kotlin.sdk.types.Tool
import kotlinx.serialization.json.JsonObject

internal class McpWireTool(
    val descriptor: Tool,
    val inputSchema: JsonObject,
    val encodedSize: Int,
) {

    class Page(val tools: List<McpWireTool>, val nextCursor: String?)
}
