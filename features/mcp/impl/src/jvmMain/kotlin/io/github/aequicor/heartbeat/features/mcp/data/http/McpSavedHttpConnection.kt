package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokens

internal class McpSavedHttpConnection(
    val record: McpConfigurationRecord,
    val destination: McpHttpDestination,
    val headers: Map<String, String>,
    val authorization: McpOAuthTokens?,
    val receivedAtEpochSeconds: Long?,
) {

    fun expiresAtOrBefore(epochSeconds: Long): Boolean {
        val receivedAt = receivedAtEpochSeconds ?: return false
        val lifetime = authorization?.validForSeconds ?: return false
        if (epochSeconds < receivedAt) return true
        return epochSeconds - receivedAt >= lifetime
    }
}
