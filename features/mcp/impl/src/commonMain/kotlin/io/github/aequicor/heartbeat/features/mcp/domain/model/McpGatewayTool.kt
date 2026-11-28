package io.github.aequicor.heartbeat.features.mcp.domain.model

import kotlinx.serialization.json.JsonObject

internal data class McpGatewayTool(
    val name: String,
    val description: String?,
    val inputSchema: JsonObject,
)
