package io.github.aequicor.heartbeat.features.mcp.data.oauth

import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpOAuthNetwork {

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun getMetadata(url: String): JsonObject?

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun registerClient(url: String, metadata: JsonObject): JsonObject

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun requestToken(url: String, parameters: Map<String, String>): JsonObject
}
