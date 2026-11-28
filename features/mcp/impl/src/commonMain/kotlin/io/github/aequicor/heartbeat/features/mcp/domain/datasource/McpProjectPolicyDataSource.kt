package io.github.aequicor.heartbeat.features.mcp.domain.datasource

import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpProjectPolicyDataSource {

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    suspend fun policy(session: McpProjectSession, connectionId: String): McpGatewayConnectionPolicy?
}
