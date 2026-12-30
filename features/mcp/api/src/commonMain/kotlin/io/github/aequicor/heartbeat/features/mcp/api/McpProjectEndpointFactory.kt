package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public fun interface McpProjectEndpointFactory {

    /** Uses a project resolved by Heartbeat. A null result leaves the session without an MCP endpoint. */
    @Throwable(CancellationException::class)
    public suspend fun open(projectId: String): McpProjectEndpoint?

    /** An isolated, revocable endpoint. No project connections or delegated servers are exposed. */
    @Throwable(CancellationException::class)
    public suspend fun openTool(
        name: String,
        description: String,
        inputSchema: String,
        submit: (String) -> String?,
    ): McpProjectEndpoint? = null
}
