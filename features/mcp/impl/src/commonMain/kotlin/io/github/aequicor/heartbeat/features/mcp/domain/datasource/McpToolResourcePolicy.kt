package io.github.aequicor.heartbeat.features.mcp.domain.datasource

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import kotlinx.serialization.json.JsonObject

internal fun interface McpToolResourcePolicy {

    fun permits(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        tool: McpGatewayTool,
        arguments: JsonObject,
    ): Boolean
}
