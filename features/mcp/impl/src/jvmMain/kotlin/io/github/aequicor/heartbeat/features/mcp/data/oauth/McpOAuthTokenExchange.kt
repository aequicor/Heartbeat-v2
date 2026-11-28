package io.github.aequicor.heartbeat.features.mcp.data.oauth

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpOAuthTokenExchange {

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun exchange(grant: McpOAuthGrant): McpOAuthTokens

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun refresh(previous: McpOAuthTokens): McpOAuthTokens
}
