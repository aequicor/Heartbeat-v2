package io.github.aequicor.heartbeat.features.mcp.data.dao

import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpEngineConnectionRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpConfigurationDao {

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun listIds(): List<String>

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun find(id: String): McpConfigurationRecord?

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun findRevision(id: String): Long?

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun engineConnections(engineId: String): List<McpEngineConnectionRecord>

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun saveEngineConnections(connections: List<McpEngineConnectionRecord>)

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun projectConnectionIds(projectId: String): List<String>

    /**
     * Returns the saved revision, or null when another write invalidated the supplied revision.
     * A record with no revision represents a new connection.
     * When [resetEngineConnections] is true, the saved transaction also forgets the last engine
     * connection state because the launch parameters or access changed.
     */
    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun save(record: McpConfigurationRecord, resetEngineConnections: Boolean = false): Long?

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun registerSecretReference(referenceId: String)

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun unlinkedSecretReferences(): List<String>

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun deleteSecretReference(referenceId: String)
}
