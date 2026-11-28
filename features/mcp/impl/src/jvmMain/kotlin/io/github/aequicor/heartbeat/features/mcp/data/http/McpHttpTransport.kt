@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.DiscoverResult
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpHttpTransport : AutoCloseable {

    @Throwable(McpHttpException::class, CancellationException::class)
    suspend fun discover(): DiscoverResult

    @Throwable(McpHttpException::class, CancellationException::class)
    suspend fun listTools(cursor: String? = null): McpWireTool.Page

    @Throwable(McpHttpException::class, CancellationException::class)
    suspend fun callTool(tool: McpWireTool, arguments: JsonObject): CallToolResult
}
