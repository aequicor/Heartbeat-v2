package io.github.aequicor.heartbeat.features.mcp.domain.model

import kotlinx.serialization.json.JsonObject

internal class McpToolConfirmationRequest(
    val session: McpProjectSession,
    val connectionId: String,
    val revision: Long,
    val tool: McpGatewayTool,
    val arguments: JsonObject,
)
