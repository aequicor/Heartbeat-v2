package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import java.io.IOException
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpStdioConnection {

    fun isAcceptingRequests(): Boolean

    @Throwable(IOException::class, CancellationException::class)
    suspend fun loadCatalog(admitDispatch: suspend () -> Boolean = { true }): List<McpWireTool>

    @Throwable(IOException::class, CancellationException::class)
    suspend fun callTool(
        tool: McpWireTool,
        arguments: JsonObject,
        admitDispatch: suspend () -> Boolean,
    ): CallToolResult

    @Throwable(CancellationException::class)
    suspend fun awaitClose()
}
