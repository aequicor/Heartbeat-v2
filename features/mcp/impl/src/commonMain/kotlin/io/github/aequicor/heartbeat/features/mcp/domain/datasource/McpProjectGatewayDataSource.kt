package io.github.aequicor.heartbeat.features.mcp.domain.datasource

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpProjectGatewayDataSource : McpProjectPolicyDataSource {

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    suspend fun tools(session: McpProjectSession, policy: McpGatewayConnectionPolicy): List<McpGatewayTool>

    /**
     * Admit the actual send only while the current project/session, revision, tool definition and
     * access deadline match the supplied values. Return null when admission is denied.
     */
    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    suspend fun sendIfCurrent(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        tool: McpGatewayTool,
        arguments: JsonObject,
    ): JsonElement?
}
