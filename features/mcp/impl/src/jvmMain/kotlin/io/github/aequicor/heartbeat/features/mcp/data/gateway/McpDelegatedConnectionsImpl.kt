package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsException
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchApproval
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDraft
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class McpDelegatedConnectionsImpl(
    private val storage: McpConfigurationStorage,
    private val facade: AiEngineFacade,
) : McpDelegatedConnections {

    override fun engines(): List<McpDelegatedConnections.Engine> = facade.availableEngines.value
        .filter { it.connection == AiEngineConnection.ACP }
        .map { McpDelegatedConnections.Engine(it.id, it.name) }

    @Throwable(CancellationException::class)
    override suspend fun prepare(draft: McpDelegatedLaunchDraft): Result<McpDelegatedLaunchApproval> = attempt {
        if (Uuid.parseOrNull(draft.id)?.toString() != draft.id) throw McpConnectionSettingsException.InvalidSettings()
        val current = storage.find(draft.id)
        if (current?.revision != draft.revision) throw McpConnectionSettingsException.Stale()
        val source = draft.details
        val environment = draft.environment.map { McpDelegatedLaunchDraft.Variable(it.name, it.value) }
        val details = McpDelegatedLaunchDetails(
            source.executable, source.prefix, source.target, source.arguments.toList(), source.engineIds.toSet(),
            environment.map { it.name },
        )
        val name = draft.name.trim()
        if (name.isEmpty() || !McpDelegatedLaunchParameters.valid(details) ||
            details.environmentNames != source.environmentNames ||
            environment.any { it.value?.contains('\u0000') == true } || !available(details)
        ) throw McpConnectionSettingsException.InvalidSettings()
        val masked = environment.filter { it.value == null }
        if (masked.isNotEmpty() && (current?.transport != "agent" ||
                masked.any { McpDelegatedLaunchParameters.slot(it.name) !in current.secretReferences })
        ) throw McpConnectionSettingsException.InvalidSettings()
        Approval(draft.id, draft.revision, name, McpDelegatedLaunchParameters.encode(details), environment)
    }

    @Throwable(CancellationException::class)
    override suspend fun enable(approved: McpDelegatedLaunchApproval): Result<String> = attempt {
        val approval = approved as? Approval ?: throw McpConnectionSettingsException.InvalidSettings()
        val current = storage.find(approval.id)
        if (current?.revision != approval.revision || !available(approval.details)) throw McpConnectionSettingsException.Stale()
        val encoded = approval.parameters
        val maskedSlots = approval.environment.filter { it.value == null }.map { McpDelegatedLaunchParameters.slot(it.name) }.toSet()
        val secrets = if (maskedSlots.isEmpty()) mutableMapOf() else {
            val revision = approval.revision ?: throw McpConnectionSettingsException.InvalidSettings()
            storage.readSecrets(approval.id, revision, maskedSlots)?.toMutableMap() ?: throw McpConnectionSettingsException.Stale()
        }
        try {
            if (!secrets.keys.containsAll(maskedSlots)) throw McpConnectionSettingsException.Stale()
            for (variable in approval.environment) {
                variable.value?.let { value -> secrets[McpDelegatedLaunchParameters.slot(variable.name)] = value.encodeToByteArray() }
            }
            val record = McpConfigurationRecord(
                approval.id, approval.name, "agent", encoded, null, null, true, approval.revision, emptyList(), emptyMap(),
            )
            if (storage.save(record, secrets) == null) throw McpConnectionSettingsException.Stale()
            approval.id
        } finally {
            secrets.values.forEach { it.fill(0) }
        }
    }

    private fun available(details: McpDelegatedLaunchDetails): Boolean {
        return engines().map { it.id }.toSet().containsAll(details.engineIds)
    }

    @Suppress("TooGenericExceptionCaught")
    @Throwable(CancellationException::class)
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: McpConnectionSettingsException) {
        Result.failure(failure)
    } catch (_: Exception) {
        Result.failure(McpConnectionSettingsException.Unavailable())
    }

    private class Approval(
        val id: String,
        val revision: Long?,
        override val name: String,
        val parameters: String,
        val environment: List<McpDelegatedLaunchDraft.Variable>,
    ) : McpDelegatedLaunchApproval {

        override val details: McpDelegatedLaunchDetails
            get() = checkNotNull(McpDelegatedLaunchParameters.decode(parameters))
    }
}
