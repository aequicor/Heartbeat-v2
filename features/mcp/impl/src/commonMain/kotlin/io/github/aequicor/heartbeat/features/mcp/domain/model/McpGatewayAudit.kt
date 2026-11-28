package io.github.aequicor.heartbeat.features.mcp.domain.model

internal data class McpGatewayAudit(
    val session: McpProjectSession,
    val connectionId: String,
    val toolName: String,
    val decision: Decision,
    val elapsedMillis: Long,
) {

    enum class Decision {
        Denied,
        Declined,
        Expired,
        Completed,
        Failed,
        Cancelled,
    }
}
