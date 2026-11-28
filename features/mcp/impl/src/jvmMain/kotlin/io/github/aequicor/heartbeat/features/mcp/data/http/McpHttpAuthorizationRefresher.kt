package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpHttpAuthorizationRefresher {

    @Throwable(
        McpOAuthException::class,
        McpConfigurationLockException::class,
        McpDatabaseException::class,
        McpSecretStoreException::class,
        CancellationException::class,
    )
    suspend fun refresh(connection: McpSavedHttpConnection): McpSavedHttpConnection?
}
