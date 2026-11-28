package io.github.aequicor.heartbeat.features.mcp.domain.model

import kotlinx.serialization.json.JsonElement

internal data class McpGatewayConnectionPolicy(
    val connectionId: String,
    val revision: Long,
    val enabled: Boolean,
    val expiresAtEpochMillis: Long?,
    val resourceScope: JsonElement,
    val permissions: Map<String, Permission>,
) {

    data class Permission(val mode: Mode, val definitionFingerprint: String)

    enum class Mode {
        Denied,
        Confirm,
        Allowed,
    }
}
