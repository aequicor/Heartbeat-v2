@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireCatalog
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJsonException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

@Throwable(McpHttpException::class, CancellationException::class)
internal suspend fun McpHttpTransport.loadCatalog(): List<McpWireTool> = withTimeoutOrNull(30.seconds) {
    if (discover().capabilities.tools == null) return@withTimeoutOrNull emptyList()
    try {
        McpWireCatalog.read(::listTools)
    } catch (_: McpWireJsonException.InvalidMessage) {
        throw McpHttpException.InvalidResponse()
    } catch (_: McpWireJsonException.LimitExceeded) {
        throw McpHttpException.LimitExceeded()
    }
} ?: throw McpHttpException.TimedOut()
