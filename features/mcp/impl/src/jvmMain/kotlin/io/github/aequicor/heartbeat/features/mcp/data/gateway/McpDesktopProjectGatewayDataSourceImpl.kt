package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.datasource.McpStoredProjectPolicyDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectGatewayDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectPolicyDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpDesktopProjectGatewayDataSourceImpl(
    private val storage: McpConfigurationStorage,
    private val http: McpProjectGatewayDataSource,
    private val stdio: McpProjectGatewayDataSource,
) : McpProjectGatewayDataSource, McpProjectPolicyDataSource by McpStoredProjectPolicyDataSourceImpl(storage) {

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun tools(session: McpProjectSession, policy: McpGatewayConnectionPolicy): List<McpGatewayTool> =
        source(policy)?.tools(session, policy).orEmpty()

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun sendIfCurrent(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        tool: McpGatewayTool,
        arguments: JsonObject,
    ): JsonElement? = source(policy)?.sendIfCurrent(session, policy, tool, arguments)

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    private suspend fun source(policy: McpGatewayConnectionPolicy): McpProjectGatewayDataSource? {
        val record = try {
            storage.find(policy.connectionId)
        } catch (_: McpDatabaseException) {
            throw McpGatewayException.Transport()
        } ?: return null
        if (record.revision != policy.revision) return null
        return when (record.transport) {
            "http" -> http
            "stdio" -> stdio
            else -> null
        }
    }
}
