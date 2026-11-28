package io.github.aequicor.heartbeat.features.mcp.domain.datasource

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpToolConfirmationRequest
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface McpToolConfirmationDataSource {

    @Throwable(CancellationException::class)
    suspend fun confirm(request: McpToolConfirmationRequest): Boolean
}
