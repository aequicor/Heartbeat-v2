@file:OptIn(io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi::class)

package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokens
import okhttp3.Challenge

internal sealed interface McpHttpConnectionCheck {

    class Ready(
        val connectionId: String,
        val expectedRevision: Long?,
        val tools: List<McpWireTool>,
        val destination: McpHttpDestination,
        val headers: Map<String, String>,
        val authorization: McpOAuthTokens?,
        val receivedAtEpochSeconds: Long?,
    ) : McpHttpConnectionCheck

    class NeedsAuthorization(
        val connectionId: String,
        val expectedRevision: Long?,
        val destination: McpHttpDestination,
        val headers: Map<String, String>,
        val challenges: List<Challenge>,
    ) : McpHttpConnectionCheck
}
