package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpStorageStartup {

    /** Returns false if orphan recovery should be retried later. */
    @Throwable(CancellationException::class)
    public suspend fun recover(): Boolean
}
