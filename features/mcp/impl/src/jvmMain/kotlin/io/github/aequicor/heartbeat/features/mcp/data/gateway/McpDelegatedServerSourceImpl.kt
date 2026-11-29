package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnectionState
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpEngineConnectionRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpDelegatedServerSourceImpl(
    private val storage: McpConfigurationStorage,
) : McpDelegatedServerSource {

    override val changes = storage.changes

    @Throwable(CancellationException::class)
    override suspend fun approvedFor(engineId: String): List<McpDelegatedServerSource.Server> {
        val ids = try {
            storage.listIds()
        } catch (_: McpDatabaseException) {
            return emptyList()
        }
        val states = try {
            storage.engineConnections(engineId).associate { it.connectionId to it.connected }
        } catch (_: McpDatabaseException) {
            emptyMap()
        }
        return ids.mapNotNull { load(it, engineId, states[it]) }
    }

    @Throwable(CancellationException::class)
    override suspend fun recordState(
        engineId: String,
        connectionIds: Set<String>,
        state: McpDelegatedConnectionState,
    ) {
        if (connectionIds.isEmpty() || state == McpDelegatedConnectionState.Unknown) return
        val connected = state == McpDelegatedConnectionState.Connected
        val records = connectionIds.map { McpEngineConnectionRecord(it, engineId, connected) }
        try {
            storage.saveEngineConnections(records)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: McpDatabaseException) {
            // The badge only shows a hint; a missing status must not fail the engine session.
        }
    }

    @Suppress("TooGenericExceptionCaught")
    @Throwable(CancellationException::class)
    private suspend fun load(
        id: String,
        engineId: String,
        connected: Boolean?,
    ): McpDelegatedServerSource.Server? {
        return try {
            val record = storage.find(id)
            if (record == null || record.transport != "agent" || !record.accessEnabled) return null
            val revision = record.revision ?: return null
            val details = McpDelegatedLaunchParameters.decode(record.parametersJson) ?: return null
            if (engineId !in details.engineIds) return null
            val slots = details.environmentNames.associateWith(McpDelegatedLaunchParameters::slot)
            val secrets = storage.readSecrets(id, revision, slots.values.toSet()) ?: return null
            val environment = try {
                slots.mapValues { (_, slot) -> secrets[slot]?.decodeToString(throwOnInvalidSequence = true) ?: return null }
            } finally {
                secrets.values.forEach { it.fill(0) }
            }
            if (!storage.matchesCurrent(id, revision) { it.accessEnabled }) return null
            McpDelegatedServerSource.Server(
                id, details.executable, details.argv, environment, details.prefix, record.name,
                when (connected) {
                    true -> McpDelegatedConnectionState.Connected
                    false -> McpDelegatedConnectionState.Disconnected
                    null -> McpDelegatedConnectionState.Unknown
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
