package io.github.aequicor.heartbeat.features.mcp.data.datasource

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectPolicyDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpStoredProjectPolicyDataSourceImpl(
    private val storage: McpConfigurationStorage,
) : McpProjectPolicyDataSource {

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun policy(session: McpProjectSession, connectionId: String): McpGatewayConnectionPolicy? {
        if (session.projectId.isBlank() || session.sessionId.isBlank()) return null
        val record = try {
            storage.find(connectionId)
        } catch (_: McpDatabaseException) {
            throw McpGatewayException.Transport()
        } ?: return null
        val revision = record.revision ?: return null
        val project = record.projects.singleOrNull { it.projectId == session.projectId } ?: return null
        val scope = try {
            Json.parseToJsonElement(project.resourceScopeJson)
        } catch (_: SerializationException) {
            return null
        }
        if (scope == JsonNull) return null
        val permissions = project.tools.associate { tool ->
            val mode = when (tool.mode) {
                "allowed" -> McpGatewayConnectionPolicy.Mode.Allowed
                "confirm" -> McpGatewayConnectionPolicy.Mode.Confirm
                else -> McpGatewayConnectionPolicy.Mode.Denied
            }
            tool.name to McpGatewayConnectionPolicy.Permission(mode, tool.definitionFingerprint)
        }
        return McpGatewayConnectionPolicy(record.id, revision, record.accessEnabled, record.expiresAtEpochMillis, scope, permissions)
    }
}
