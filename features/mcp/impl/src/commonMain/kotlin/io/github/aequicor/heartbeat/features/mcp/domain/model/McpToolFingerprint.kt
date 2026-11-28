package io.github.aequicor.heartbeat.features.mcp.domain.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.ByteString.Companion.encodeUtf8

internal fun McpGatewayTool.definitionFingerprint(): String =
    JsonArray(listOf(JsonPrimitive(name), description?.let(::JsonPrimitive) ?: JsonNull, inputSchema.canonical()))
        .toString().encodeUtf8().sha256().hex()

internal fun JsonElement.canonical(): JsonElement = when (this) {
    is JsonObject -> JsonObject(entries.sortedBy { it.key }.associate { (key, value) -> key to value.canonical() })
    is JsonArray -> JsonArray(map(JsonElement::canonical))
    is JsonPrimitive -> this
}
