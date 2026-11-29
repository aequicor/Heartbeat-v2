package io.github.aequicor.heartbeat.features.mcp.data.dao

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpEngineConnectionRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.db.McpConfigurationQueries
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpConfigurationDaoImpl(
    private val connection: DatabaseConnection,
    private val ioDispatcher: CoroutineDispatcher,
) : McpConfigurationDao {

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun listIds(): List<String> = access { selectConnectionIds().executeAsList() }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun find(id: String): McpConfigurationRecord? = access {
        transactionWithResult {
            val row = selectConnection(id).executeAsOneOrNull() ?: return@transactionWithResult null
            val tools = selectToolPermissions(id).executeAsList().groupBy { it.project_id }
            McpConfigurationRecord(
                id = row.id,
                name = row.name,
                transport = row.transport,
                parametersJson = row.parameters_json,
                durationSeconds = row.duration_seconds,
                expiresAtEpochMillis = row.expires_at_epoch_millis,
                accessEnabled = row.access_enabled == 1L,
                revision = row.revision,
                projects = selectProjectAccess(id).executeAsList().map { project ->
                    McpConfigurationRecord.ProjectAccess(
                        projectId = project.project_id,
                        resourceScopeJson = project.resource_scope_json,
                        tools = tools[project.project_id].orEmpty().map { tool ->
                            McpConfigurationRecord.ToolPermission(tool.tool_name, tool.mode, tool.definition_fingerprint)
                        },
                    )
                },
                secretReferences = selectSecretReferences(id).executeAsList().associate { it.slot to it.reference_id },
            )
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun findRevision(id: String): Long? = access {
        selectConnectionRevision(id).executeAsOneOrNull()
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun engineConnections(engineId: String): List<McpEngineConnectionRecord> = access {
        selectEngineConnections(engineId).executeAsList().map { row ->
            McpEngineConnectionRecord(row.connection_id, row.engine_id, row.connected == 1L)
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun saveEngineConnections(connections: List<McpEngineConnectionRecord>): Unit = access {
        transaction {
            for (connection in connections) {
                insertEngineConnection(connection.connectionId, connection.engineId, if (connection.connected) 1L else 0L)
            }
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun projectConnectionIds(projectId: String): List<String> = access {
        selectConnectionIdsForProject(projectId).executeAsList()
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun save(record: McpConfigurationRecord, resetEngineConnections: Boolean): Long? = access {
        transactionWithResult {
            val expectedRevision = record.revision
            val accessEnabled = if (record.accessEnabled) 1L else 0L
            val newRevision = if (expectedRevision == null) {
                insertConnection(
                    record.id, record.name, record.transport, record.parametersJson,
                    record.durationSeconds, record.expiresAtEpochMillis, accessEnabled,
                )
                0L
            } else {
                updateConnection(
                    record.name, record.transport, record.parametersJson, record.durationSeconds,
                    record.expiresAtEpochMillis, accessEnabled, record.id, expectedRevision,
                )
                if (lastStatementChangeCount().executeAsOne() == 0L) return@transactionWithResult null
                expectedRevision + 1
            }
            deleteProjectAccess(record.id)
            for (project in record.projects) {
                insertProjectAccess(record.id, project.projectId, project.resourceScopeJson)
                for (tool in project.tools) {
                    insertToolPermission(record.id, project.projectId, tool.name, tool.mode, tool.definitionFingerprint)
                }
            }
            deleteConnectionSecretLinks(record.id)
            for ((slot, referenceId) in record.secretReferences) {
                linkSecretReference(record.id, slot, referenceId)
            }
            // Any launch-parameter or access change invalidates the previous engine connection result.
            if (resetEngineConnections) deleteEngineConnections(record.id)
            newRevision
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun registerSecretReference(referenceId: String): Unit = access {
        registerSecretReference(referenceId)
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun unlinkedSecretReferences(): List<String> = access {
        selectUnlinkedSecretReferences().executeAsList()
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    override suspend fun deleteSecretReference(referenceId: String): Unit = access {
        deleteSecretReference(referenceId)
    }

    @Suppress("TooGenericExceptionCaught")
    @Throwable(McpDatabaseException::class, CancellationException::class)
    private suspend fun <T> access(block: McpConfigurationQueries.() -> T): T = withContext(ioDispatcher) {
        try {
            McpConfigurationQueries(connection.driver).block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw McpDatabaseException(failure)
        }
    }
}
