package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import kotlinx.serialization.json.JsonArray

internal data class McpProjectEndpointPage(val sdkResult: ListToolsResult, val wireTools: JsonArray, val wireBytes: Int)
