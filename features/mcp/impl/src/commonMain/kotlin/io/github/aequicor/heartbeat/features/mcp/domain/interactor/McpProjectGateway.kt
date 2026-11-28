package io.github.aequicor.heartbeat.features.mcp.domain.interactor

import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession

internal fun interface McpProjectGateway {

    fun bind(session: McpProjectSession): McpProjectToolChannel
}
