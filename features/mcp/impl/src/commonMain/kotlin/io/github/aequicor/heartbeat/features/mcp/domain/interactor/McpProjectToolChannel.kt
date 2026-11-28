package io.github.aequicor.heartbeat.features.mcp.domain.interactor

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpProjectToolChannel {

    @Throwable(CancellationException::class)
    suspend fun listTools(connectionId: String): Result<List<McpGatewayTool>>

    @Throwable(CancellationException::class)
    suspend fun callTool(connectionId: String, name: String, arguments: JsonObject): Result<JsonElement>
}
