package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpEndpointCatalog {

    @Throwable(CancellationException::class)
    suspend fun list(): McpProjectEndpointPage

    @Throwable(CancellationException::class)
    suspend fun call(alias: String, arguments: JsonObject): CallToolResult
}
