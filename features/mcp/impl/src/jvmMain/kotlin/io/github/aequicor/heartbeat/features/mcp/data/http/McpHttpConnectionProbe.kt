package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpHttpConnectionProbe {

    @Throwable(McpHttpException::class, CancellationException::class)
    suspend fun inspect(
        connectionId: String,
        expectedRevision: Long?,
        endpoint: String,
        allowLocalAddresses: Boolean,
        headers: Map<String, String>,
    ): McpHttpConnectionCheck

    @Throwable(
        McpHttpException::class, McpConfigurationLockException::class, McpDatabaseException::class,
        McpSecretStoreException::class, McpOAuthException::class, CancellationException::class,
    )
    suspend fun inspectSaved(record: McpConfigurationRecord): McpHttpConnectionCheck?

    @Throwable(McpHttpException::class, McpOAuthException::class, CancellationException::class)
    suspend fun authorize(attempt: McpHttpConnectionCheck.NeedsAuthorization): McpHttpConnectionCheck.Ready
}
