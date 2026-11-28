package io.github.aequicor.heartbeat.features.mcp.data.oauth

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpOAuthAuthorizationCodeFlow {

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun authorize(request: McpOAuthAuthorizationRequest): McpOAuthGrant
}
