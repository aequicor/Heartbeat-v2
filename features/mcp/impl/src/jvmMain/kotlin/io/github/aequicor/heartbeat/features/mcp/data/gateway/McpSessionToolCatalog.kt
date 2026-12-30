package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal class McpSessionToolCatalog(
    private val name: String,
    description: String,
    inputSchema: String,
    private val submit: (String) -> String?,
) : McpEndpointCatalog {

    private val page: McpProjectEndpointPage

    init {
        val schema = McpJson.parseToJsonElement(inputSchema).jsonObject
        val definition = Tool(
            name = name, description = description,
            inputSchema = McpJson.decodeFromJsonElement(ToolSchema.serializer(), schema),
        )
        val encoded = McpJson.encodeToJsonElement(Tool.serializer(), definition).jsonObject
        val wire = JsonArray(listOf(JsonObject(encoded + ("inputSchema" to schema))))
        val size = wire.toString().encodeToByteArray().size
        page = McpProjectEndpointPage(ListToolsResult(listOf(definition)), wire, size)
    }

    override suspend fun list(): McpProjectEndpointPage = page

    override suspend fun call(alias: String, arguments: JsonObject): CallToolResult {
        val error = if (alias == name) submit(arguments.toString()) else "Unknown session tool."
        return CallToolResult(
            content = listOf(TextContent(error ?: "Accepted. End the turn without repeating the submission.")),
            isError = error != null,
        )
    }
}
