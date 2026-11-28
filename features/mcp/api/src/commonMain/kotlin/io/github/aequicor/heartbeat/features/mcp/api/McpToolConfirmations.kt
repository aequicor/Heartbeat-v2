package io.github.aequicor.heartbeat.features.mcp.api

import kotlinx.coroutines.flow.StateFlow

public interface McpToolConfirmations {

    public val current: StateFlow<McpToolConfirmation?>

    public fun respond(requestId: String, approved: Boolean)
}
