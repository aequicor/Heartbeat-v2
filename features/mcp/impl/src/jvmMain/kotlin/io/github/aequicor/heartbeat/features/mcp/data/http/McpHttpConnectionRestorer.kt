package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpHttpConnectionRestorer {

    @Throwable(
        McpHttpException::class,
        McpConfigurationLockException::class,
        McpDatabaseException::class,
        McpSecretStoreException::class,
        CancellationException::class,
    )
    suspend fun restore(record: McpConfigurationRecord): McpSavedHttpConnection?
}
