package io.github.aequicor.heartbeat.features.mcp.data.protocol

import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable

internal object McpWireToolPage {

    @Throwable(McpWireJsonException.InvalidMessage::class)
    fun decode(result: JsonObject, acceptsSchema: (JsonObject) -> Boolean = { true }): McpWireTool.Page {
        val tools = result["tools"] as? JsonArray ?: throw McpWireJsonException.InvalidMessage()
        val accepted = tools.mapNotNull { value ->
            val tool = value as? JsonObject ?: throw McpWireJsonException.InvalidMessage()
            val schema = tool["inputSchema"] as? JsonObject ?: throw McpWireJsonException.InvalidMessage()
            if (acceptsSchema(schema)) tool to schema else null
        }
        val filtered = JsonObject(result + ("tools" to JsonArray(accepted.map { it.first })))
        val decoded = try {
            McpJson.decodeFromJsonElement(ListToolsResult.serializer(), filtered)
        } catch (_: SerializationException) {
            throw McpWireJsonException.InvalidMessage()
        }
        val entries = decoded.tools.zip(accepted) { descriptor, (raw, schema) ->
            McpWireTool(descriptor, schema, raw.toString().encodeToByteArray().size)
        }
        return McpWireTool.Page(entries, decoded.nextCursor)
    }
}
