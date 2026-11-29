package io.github.aequicor.heartbeat.features.mcp.data.configuration

import io.github.aequicor.heartbeat.features.mcp.data.dao.McpConfigurationDao
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpEngineConnectionRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.secret.McpSecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal class McpConfigurationStorageImpl(
    private val dao: McpConfigurationDao,
    private val secretStore: McpSecretStore,
    private val lock: McpConfigurationLock,
) : McpConfigurationStorage {

    private val committedChanges = MutableStateFlow(0L)

    override val changes = committedChanges.map { Unit }

    override fun newConnectionId(): String = Uuid.random().toString()

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun listIds(): List<String> = dao.listIds()

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun find(id: String): McpConfigurationRecord? = dao.find(id)

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun engineConnections(engineId: String): List<McpEngineConnectionRecord> =
        dao.engineConnections(engineId)

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun saveEngineConnections(connections: List<McpEngineConnectionRecord>) {
        dao.saveEngineConnections(connections)
        committedChanges.update { it + 1 }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun projectConnectionIds(projectId: String): List<String> = dao.projectConnectionIds(projectId)

    @Throwable(McpDatabaseException::class, McpConfigurationLockException::class, CancellationException::class)
    override suspend fun matchesCurrent(
        id: String,
        revision: Long,
        predicate: (McpConfigurationRecord) -> Boolean,
    ): Boolean = lock.withLock {
        val current = dao.find(id)
        current?.revision == revision && predicate(current)
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun awaitRevisionChange(id: String, revision: Long) {
        while (true) {
            val observedChanges = committedChanges.value
            if (dao.findRevision(id) != revision) return
            // Another process may write the same database without publishing this notification.
            withTimeoutOrNull(1.seconds) { committedChanges.first { it != observedChanges } }
        }
    }

    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    override suspend fun save(
        record: McpConfigurationRecord,
        secretUpdates: Map<String, ByteArray?>,
        expiresAtCommit: (() -> Long)?,
    ): Long? =
        lock.withLock {
            val current = dao.find(record.id)
            if (current?.revision != record.revision) return@withLock null

            val references = mutableMapOf<String, String>()
            if (current != null && current.transport == record.transport && current.parametersJson == record.parametersJson) {
                references.putAll(current.secretReferences)
            }
            for ((slot, value) in secretUpdates) {
                if (value == null) {
                    references.remove(slot)
                } else {
                    val referenceId = Uuid.random().toString()
                    dao.registerSecretReference(referenceId)
                    secretStore.write(referenceId, value)
                    references[slot] = referenceId
                }
            }
            val expiresAt = expiresAtCommit?.invoke() ?: record.expiresAtEpochMillis
            val resetEngineConnections = current == null ||
                current.transport != record.transport ||
                current.parametersJson != record.parametersJson ||
                current.accessEnabled != record.accessEnabled
            dao.save(
                record.copy(expiresAtEpochMillis = expiresAt, secretReferences = references),
                resetEngineConnections,
            ).also { savedRevision ->
                if (savedRevision != null) committedChanges.update { it + 1 }
            }
        }

    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    override suspend fun readSecrets(connectionId: String, revision: Long, slots: Set<String>): Map<String, ByteArray>? = lock.withLock {
        val current = dao.find(connectionId)
        if (current?.revision != revision) return@withLock null
        val values = mutableMapOf<String, ByteArray>()
        var loaded = false
        try {
            for (slot in slots) {
                val referenceId = current.secretReferences[slot] ?: continue
                values[slot] = secretStore.read(referenceId) ?: throw McpSecretStoreException()
            }
            loaded = true
            values
        } finally {
            if (!loaded) values.values.forEach { it.fill(0) }
        }
    }

    @Throwable(McpDatabaseException::class, McpSecretStoreException::class, McpConfigurationLockException::class, CancellationException::class)
    override suspend fun recoverUnlinkedSecrets(): Unit = lock.withLock {
        for (referenceId in dao.unlinkedSecretReferences()) {
            secretStore.delete(referenceId)
            dao.deleteSecretReference(referenceId)
        }
    }
}
