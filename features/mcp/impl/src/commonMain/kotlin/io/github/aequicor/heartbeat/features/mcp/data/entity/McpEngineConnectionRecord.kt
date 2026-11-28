package io.github.aequicor.heartbeat.features.mcp.data.entity

import kotlinx.serialization.Serializable

@Serializable
internal data class McpEngineConnectionRecord(
    val connectionId: String,
    val engineId: String,
    val connected: Boolean,
)
