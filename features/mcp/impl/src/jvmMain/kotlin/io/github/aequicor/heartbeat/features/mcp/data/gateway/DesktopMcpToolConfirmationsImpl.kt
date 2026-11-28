package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmation
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmations
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpToolConfirmationDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpToolConfirmationRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.selects.select
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class DesktopMcpToolConfirmationsImpl(
    private val storage: McpConfigurationStorage,
) : McpToolConfirmations, McpToolConfirmationDataSource {

    private val lock = Any()
    private val pending = linkedMapOf<String, Pending>()
    private val active = MutableStateFlow<McpToolConfirmation?>(null)
    override val current: StateFlow<McpToolConfirmation?> = active.asStateFlow()

    @Throwable(CancellationException::class)
    override suspend fun confirm(request: McpToolConfirmationRequest): Boolean = try {
        val record = storage.find(request.connectionId)
        if (record == null || record.revision != request.revision || !record.accessEnabled) {
            false
        } else {
            ask(request, record.name)
        }
    } catch (_: McpDatabaseException) {
        false
    }

    override fun respond(requestId: String, approved: Boolean) {
        synchronized(lock) {
            if (active.value?.id != requestId) return
            val request = pending.remove(requestId) ?: return
            active.value = pending.values.firstOrNull()?.prompt
            request.answer.complete(approved)
        }
    }

    @Throwable(McpDatabaseException::class, CancellationException::class)
    private suspend fun ask(request: McpToolConfirmationRequest, connectionName: String): Boolean = coroutineScope {
        val prompt = McpToolConfirmation(
            Uuid.random().toString(), request.session.projectId, connectionName, request.tool.name, request.arguments.toString(),
        )
        val item = Pending(prompt)
        synchronized(lock) {
            if (pending.size == maxPending) return@coroutineScope false
            pending[prompt.id] = item
            active.value = pending.values.first().prompt
        }
        val invalidation = async { storage.awaitRevisionChange(request.connectionId, request.revision) }
        try {
            select {
                invalidation.onAwait { false }
                item.answer.onAwait { it }
            }
        } finally {
            invalidation.cancel()
            synchronized(lock) {
                pending.remove(prompt.id)
                active.value = pending.values.firstOrNull()?.prompt
            }
        }
    }

    private class Pending(val prompt: McpToolConfirmation) {
        val answer = CompletableDeferred<Boolean>()
    }

    private companion object {

        const val maxPending = 16
    }
}
