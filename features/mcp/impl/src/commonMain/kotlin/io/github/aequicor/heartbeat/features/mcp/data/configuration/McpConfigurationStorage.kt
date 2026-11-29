package io.github.aequicor.heartbeat.features.mcp.data.configuration

import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpEngineConnectionRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlinx.coroutines.flow.Flow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpConfigurationStorage {

    val changes: Flow<Unit>

    fun newConnectionId(): String

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun listIds(): List<String>

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun find(id: String): McpConfigurationRecord?

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun engineConnections(engineId: String): List<McpEngineConnectionRecord>

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun saveEngineConnections(connections: List<McpEngineConnectionRecord>)

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun projectConnectionIds(projectId: String): List<String>

    @Throwable(McpDatabaseException::class, McpConfigurationLockException::class, CancellationException::class)
    suspend fun matchesCurrent(id: String, revision: Long, predicate: (McpConfigurationRecord) -> Boolean): Boolean

    @Throwable(McpDatabaseException::class, CancellationException::class)
    suspend fun awaitRevisionChange(id: String, revision: Long)

    /**
     * Returns the saved revision, or null for a stale edit.
     * A null value in [secretUpdates] removes the corresponding secret.
     */
    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    suspend fun save(
        record: McpConfigurationRecord,
        secretUpdates: Map<String, ByteArray?>,
        expiresAtCommit: (() -> Long)? = null,
    ): Long?

    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    suspend fun readSecrets(connectionId: String, revision: Long, slots: Set<String>): Map<String, ByteArray>?

    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    suspend fun recoverUnlinkedSecrets()
}
