package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import java.io.IOException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

internal class McpStoredStdioProjectAccessImpl(
    private val storage: McpConfigurationStorage,
    private val record: McpConfigurationRecord,
    private val policy: McpGatewayConnectionPolicy,
    projectId: String,
    private val launcher: McpStdioProjectProcessLauncher,
    private val clock: Clock,
) : McpStdioProjectAccess {

    override val key = McpStdioProjectAccess.Key(projectId, record.id)

    override val revision = policy.revision

    @Throwable(IOException::class, CancellationException::class)
    override suspend fun isCurrent(): Boolean = matches()

    @Throwable(IOException::class, CancellationException::class)
    suspend fun mayDispatch(toolName: String): Boolean = matches(toolName)

    @Throwable(IOException::class, CancellationException::class)
    override suspend fun awaitInvalidation() {
        try {
            val expiresAt = policy.expiresAtEpochMillis
            if (expiresAt == null) {
                storage.awaitRevisionChange(key.connectionId, revision)
            } else {
                val remaining = expiresAt - clock.now().toEpochMilliseconds()
                if (remaining > 0) withTimeoutOrNull(remaining) { storage.awaitRevisionChange(key.connectionId, revision) }
            }
        } catch (_: McpDatabaseException) {
            throw IOException("MCP stdio project access could not be observed")
        }
    }

    @Throwable(IOException::class)
    override fun startProcess(): ManagedStdioProcess = launcher.start(record, key.projectId)

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun matches(toolName: String? = null): Boolean = try {
        storage.matchesCurrent(key.connectionId, revision) { current ->
            val project = current.projects.singleOrNull { it.projectId == key.projectId } ?: return@matchesCurrent false
            val scope = Json.parseToJsonElement(project.resourceScopeJson)
            current.transport == "stdio" && current.accessEnabled &&
                current.expiresAtEpochMillis == policy.expiresAtEpochMillis && scope == policy.resourceScope &&
                (current.expiresAtEpochMillis?.let { it > clock.now().toEpochMilliseconds() } ?: true) &&
                (toolName == null || permissionMatches(project, toolName))
        }
    } catch (_: SerializationException) {
        false
    } catch (_: McpDatabaseException) {
        throw IOException("MCP stdio project access could not be verified")
    } catch (_: McpConfigurationLockException) {
        throw IOException("MCP stdio project access could not be verified")
    }

    private fun permissionMatches(project: McpConfigurationRecord.ProjectAccess, toolName: String): Boolean {
        val expected = policy.permissions[toolName] ?: return false
        val stored = project.tools.singleOrNull { it.name == toolName } ?: return false
        val mode = when (expected.mode) {
            McpGatewayConnectionPolicy.Mode.Allowed -> "allowed"
            McpGatewayConnectionPolicy.Mode.Confirm -> "confirm"
            McpGatewayConnectionPolicy.Mode.Denied -> return false
        }
        return stored.mode == mode && stored.definitionFingerprint == expected.definitionFingerprint
    }
}
