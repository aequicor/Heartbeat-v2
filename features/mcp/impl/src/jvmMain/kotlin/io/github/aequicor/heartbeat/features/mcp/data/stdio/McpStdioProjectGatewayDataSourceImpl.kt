package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.datasource.McpStoredProjectPolicyDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectGatewayDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectPolicyDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import io.github.aequicor.heartbeat.features.mcp.domain.model.definitionFingerprint
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import java.io.IOException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpStdioProjectGatewayDataSourceImpl(
    private val storage: McpConfigurationStorage,
    private val sessions: McpStdioProjectSessions,
    private val launcher: McpStdioProjectProcessLauncher?,
    private val clock: Clock = Clock.System,
) : McpProjectGatewayDataSource, McpProjectPolicyDataSource by McpStoredProjectPolicyDataSourceImpl(storage) {

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun tools(session: McpProjectSession, policy: McpGatewayConnectionPolicy): List<McpGatewayTool> =
        withSession(session, policy) { connection, access ->
            connection.loadCatalog(access::isCurrent).map { it.toGatewayTool() }
        }.orEmpty()

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun sendIfCurrent(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        tool: McpGatewayTool,
        arguments: JsonObject,
    ): JsonElement? {
        val permission = policy.permissions[tool.name] ?: return null
        val fingerprint = tool.definitionFingerprint()
        if (permission.mode == McpGatewayConnectionPolicy.Mode.Denied || permission.definitionFingerprint != fingerprint) return null
        return withSession(session, policy) { connection, access ->
            if (!access.mayDispatch(tool.name)) return@withSession null
            val current = connection.loadCatalog { access.mayDispatch(tool.name) }
                .firstOrNull { it.descriptor.name == tool.name } ?: return@withSession null
            if (current.toGatewayTool().definitionFingerprint() != fingerprint) return@withSession null
            val result = connection.callTool(current, arguments) { access.mayDispatch(tool.name) }
            McpJson.encodeToJsonElement(CallToolResult.serializer(), result)
        }
    }

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    private suspend fun <T> withSession(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        operation: suspend (McpStdioConnection, McpStoredStdioProjectAccessImpl) -> T,
    ): T? {
        val readyLauncher = launcher ?: return null
        if (session.projectId.isBlank() || session.sessionId.isBlank() || !policy.enabled) return null
        val record = try {
            storage.find(policy.connectionId)
        } catch (_: McpDatabaseException) {
            throw McpGatewayException.Transport()
        } ?: return null
        if (record.revision != policy.revision || record.transport != "stdio") return null
        val access = McpStoredStdioProjectAccessImpl(storage, record, policy, session.projectId, readyLauncher, clock)
        return try {
            if (!access.isCurrent()) return null
            sessions.use(access) { operation(it, access) }
        } catch (_: McpStdioDispatchDeniedException) {
            null
        } catch (_: IOException) {
            val current = try {
                access.isCurrent()
            } catch (_: IOException) {
                throw McpGatewayException.Transport()
            }
            if (current) throw McpGatewayException.Transport()
            null
        }
    }

    private fun McpWireTool.toGatewayTool(): McpGatewayTool =
        McpGatewayTool(descriptor.name, descriptor.description, inputSchema)
}
