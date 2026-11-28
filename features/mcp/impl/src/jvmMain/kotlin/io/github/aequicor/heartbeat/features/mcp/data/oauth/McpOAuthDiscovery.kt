package io.github.aequicor.heartbeat.features.mcp.data.oauth

import okhttp3.Challenge
import okhttp3.HttpUrl
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpOAuthDiscovery {

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun discover(resource: HttpUrl, challenges: List<Challenge>): McpOAuthAuthorizationRequest
}
