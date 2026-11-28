@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.datasource.McpStoredProjectPolicyDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectGatewayDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectPolicyDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import io.github.aequicor.heartbeat.features.mcp.domain.model.definitionFingerprint
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpHttpProjectGatewayDataSourceImpl(
    private val storage: McpConfigurationStorage,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: Clock = Clock.System,
) : McpProjectGatewayDataSource, McpProjectPolicyDataSource by McpStoredProjectPolicyDataSourceImpl(storage) {

    private val restorer = McpHttpConnectionRestorerImpl(storage)
    private val requestSlots = Semaphore(maxConcurrentRequests)

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun tools(session: McpProjectSession, policy: McpGatewayConnectionPolicy): List<McpGatewayTool> =
        withTransport(session, policy) { transport ->
            transport.loadCatalog().map { it.toGatewayTool() }
        }.orEmpty()

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    override suspend fun sendIfCurrent(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        tool: McpGatewayTool,
        arguments: JsonObject,
    ): JsonElement? {
        val fingerprint = tool.definitionFingerprint()
        val permission = policy.permissions[tool.name] ?: return null
        if (permission.mode == McpGatewayConnectionPolicy.Mode.Denied || permission.definitionFingerprint != fingerprint) return null
        return withTransport(session, policy, tool.name) { transport ->
            val current = transport.loadCatalog().firstOrNull { it.descriptor.name == tool.name } ?: return@withTransport null
            if (current.toGatewayTool().definitionFingerprint() != fingerprint) return@withTransport null
            val result = transport.callTool(current, arguments)
            McpJson.encodeToJsonElement(CallToolResult.serializer(), result)
        }
    }

    @Throwable(McpGatewayException.Transport::class, CancellationException::class)
    private suspend fun <T> withTransport(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        toolName: String? = null,
        action: suspend (McpHttpTransport) -> T,
    ): T? {
        if (session.projectId.isBlank() || session.sessionId.isBlank() || !policy.enabled) return null
        if (!requestSlots.tryAcquire()) throw McpGatewayException.Transport()
        try {
            val record = storage.find(policy.connectionId)?.takeIf { it.revision == policy.revision } ?: return null
            if (!record.accessEnabled || record.expiresAtEpochMillis?.let { it <= clock.now().toEpochMilliseconds() } == true ||
                record.projects.none { it.projectId == session.projectId }
            ) return null
            val saved = restorer.restore(record) ?: return null
            val tokens = saved.authorization
            if (saved.expiresAtOrBefore(clock.now().epochSeconds)) throw McpGatewayException.Transport()
            val headers = if (tokens == null) saved.headers else
                saved.headers.filterKeys { !it.equals("Authorization", ignoreCase = true) } +
                    ("Authorization" to "Bearer ${tokens.accessToken}")
            return McpHttpTransportImpl(saved.destination, headers, ioDispatcher, admitDispatch = {
                canDispatch(session, policy, saved, toolName)
            }).use { transport ->
                val result = exchangeUntilInvalidated(policy) { action(transport) }
                result?.takeIf { canDispatch(session, policy, saved, toolName) }
            }
        } catch (_: McpHttpException.DispatchDenied) {
            return null
        } catch (_: McpHttpException) {
            throw McpGatewayException.Transport()
        } catch (_: McpDatabaseException) {
            throw McpGatewayException.Transport()
        } catch (_: McpConfigurationLockException) {
            throw McpGatewayException.Transport()
        } catch (_: McpSecretStoreException) {
            throw McpGatewayException.Transport()
        } finally {
            requestSlots.release()
        }
    }

    @Throwable(McpHttpException::class, McpDatabaseException::class, CancellationException::class)
    private suspend fun <T> exchangeUntilInvalidated(
        policy: McpGatewayConnectionPolicy,
        exchange: suspend () -> T,
    ): T? = coroutineScope {
        val invalidation = async { awaitInvalidation(policy) }
        val request = async { exchange() }
        try {
            select {
                invalidation.onAwait { null }
                request.onAwait { it }
            }
        } finally {
            request.cancel()
            invalidation.cancel()
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    private suspend fun awaitInvalidation(policy: McpGatewayConnectionPolicy) {
        val deadline = policy.expiresAtEpochMillis
        if (deadline == null) {
            storage.awaitRevisionChange(policy.connectionId, policy.revision)
        } else {
            val remainingMillis = deadline - clock.now().toEpochMilliseconds()
            if (remainingMillis <= 0) return
            withTimeoutOrNull(remainingMillis) {
                storage.awaitRevisionChange(policy.connectionId, policy.revision)
            }
        }
    }

    @Throwable(CancellationException::class)
    private suspend fun canDispatch(
        session: McpProjectSession,
        policy: McpGatewayConnectionPolicy,
        saved: McpSavedHttpConnection,
        toolName: String?,
    ): Boolean = try {
        storage.matchesCurrent(policy.connectionId, policy.revision) { current ->
            val now = clock.now()
            val project = current.projects.singleOrNull { it.projectId == session.projectId } ?: return@matchesCurrent false
            if (toolName != null) {
                val expected = policy.permissions[toolName] ?: return@matchesCurrent false
                val stored = project.tools.singleOrNull { it.name == toolName } ?: return@matchesCurrent false
                val modeMatches = when (expected.mode) {
                    McpGatewayConnectionPolicy.Mode.Allowed -> stored.mode == "allowed"
                    McpGatewayConnectionPolicy.Mode.Confirm -> stored.mode == "confirm"
                    McpGatewayConnectionPolicy.Mode.Denied -> false
                }
                if (!modeMatches || stored.definitionFingerprint != expected.definitionFingerprint) return@matchesCurrent false
            }
            current.accessEnabled &&
                (current.expiresAtEpochMillis?.let { it > now.toEpochMilliseconds() } ?: true) &&
                !saved.expiresAtOrBefore(now.epochSeconds)
        }
    } catch (_: McpDatabaseException) {
        false
    } catch (_: McpConfigurationLockException) {
        false
    }

    private fun McpWireTool.toGatewayTool(): McpGatewayTool =
        McpGatewayTool(descriptor.name, descriptor.description, inputSchema)

    private companion object {

        const val maxConcurrentRequests = 16
    }
}
