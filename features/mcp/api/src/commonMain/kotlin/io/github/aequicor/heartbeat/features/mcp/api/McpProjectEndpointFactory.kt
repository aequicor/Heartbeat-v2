package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public fun interface McpProjectEndpointFactory {

    /** Uses a project resolved by Heartbeat. A null result leaves the session without an MCP endpoint. */
    @Throwable(CancellationException::class)
    public suspend fun open(projectId: String): McpProjectEndpoint?
}
