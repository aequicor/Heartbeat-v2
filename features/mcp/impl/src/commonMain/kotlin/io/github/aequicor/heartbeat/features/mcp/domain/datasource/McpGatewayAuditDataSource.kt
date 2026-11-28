package io.github.aequicor.heartbeat.features.mcp.domain.datasource

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayAudit

internal fun interface McpGatewayAuditDataSource {

    fun append(event: McpGatewayAudit)
}
