package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.domain.interactor.McpProjectToolChannel
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsResult
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okio.ByteString.Companion.encodeUtf8
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpProjectEndpointCatalog(
    private val projectId: String,
    private val storage: McpConfigurationStorage,
    private val channel: McpProjectToolChannel,
) : McpEndpointCatalog {

    private val exposedTools = AtomicReference<Map<String, ToolAddress>>(emptyMap())

    @Throwable(CancellationException::class)
    override suspend fun list(): McpProjectEndpointPage {
        val connections = connections()
        val addresses = linkedMapOf<String, ToolAddress>()
        val tools = mutableListOf<Tool>()
        val wireTools = mutableListOf<JsonObject>()
        var bytes = 0
        for (connection in connections.take(maxConnections)) {
            for (tool in channel.listTools(connection).getOrNull().orEmpty()) {
                if (tools.size == maxTools) break
                val alias = "tool_" + "$connection\u0000${tool.name}".encodeUtf8().sha256().hex().take(40)
                if (alias in addresses) continue
                val schema = try {
                    McpJson.decodeFromJsonElement(ToolSchema.serializer(), tool.inputSchema)
                } catch (_: SerializationException) {
                    continue
                }
                val definition = Tool(name = alias, description = tool.description, title = tool.name, inputSchema = schema)
                val encoded = McpJson.encodeToJsonElement(Tool.serializer(), definition).jsonObject
                val wireDefinition = JsonObject(encoded + ("inputSchema" to tool.inputSchema))
                val size = wireDefinition.toString().encodeToByteArray().size + 1
                if (bytes + size > maxCatalogBytes) break
                bytes += size
                tools += definition
                wireTools += wireDefinition
                addresses[alias] = ToolAddress(connection, tool.name)
            }
            if (tools.size == maxTools || bytes == maxCatalogBytes) break
        }
        exposedTools.set(addresses.toMap())
        return McpProjectEndpointPage(ListToolsResult(tools), JsonArray(wireTools), bytes + 2)
    }

    private suspend fun connections(): List<String> = try {
        storage.projectConnectionIds(projectId)
    } catch (_: McpDatabaseException) {
        emptyList()
    }

    @Throwable(CancellationException::class)
    override suspend fun call(alias: String, arguments: JsonObject): CallToolResult {
        val result = exposedTools.get()[alias]?.let { address ->
            channel.callTool(address.connectionId, address.name, arguments).getOrNull()
        } ?: return unavailable()
        return try {
            McpJson.decodeFromJsonElement(CallToolResult.serializer(), result)
        } catch (_: SerializationException) {
            unavailable()
        }
    }

    private fun unavailable(): CallToolResult = CallToolResult(
        content = listOf(TextContent("The MCP tool is unavailable for this session.")),
        isError = true,
    )

    private data class ToolAddress(val connectionId: String, val name: String)

    private companion object {

        const val maxConnections = 32
        const val maxTools = 512
        const val maxCatalogBytes = 512 * 1024
    }
}
