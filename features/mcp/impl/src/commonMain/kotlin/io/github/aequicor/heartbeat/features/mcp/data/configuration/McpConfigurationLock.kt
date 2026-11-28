package io.github.aequicor.heartbeat.features.mcp.data.configuration

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpConfigurationLock {

    @Throwable(McpConfigurationLockException::class, CancellationException::class)
    suspend fun <T> withLock(action: suspend () -> T): T
}
