package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.server.application.createApplicationPlugin
import io.ktor.util.AttributeKey
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCMessage
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCResponse
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal val mcpCatalogPage = AttributeKey<AtomicReference<McpProjectEndpointPage?>>("McpCatalogPage")

private const val maxBatchCatalogBytes = 1024 * 1024

// The SDK owns the RPC envelope, but its ToolSchema drops additional top-level JSON Schema keywords.
internal val mcpProjectEndpointSchemaResponse = createApplicationPlugin("McpProjectEndpointSchemaResponse") {
    onCallRespond { call ->
        val page = call.attributes.getOrNull(mcpCatalogPage)?.get() ?: return@onCallRespond
        transformBody { body ->
            when {
                body is JSONRPCResponse && body.result === page.sdkResult ->
                    TextContent(encodeMessage(body, page).toString(), ContentType.Application.Json)
                body is List<*> && body.any { it is JSONRPCResponse && it.result === page.sdkResult } -> {
                    val encoded = body.filterIsInstance<JSONRPCMessage>()
                    val catalogs = encoded.count { it is JSONRPCResponse && it.result === page.sdkResult }
                    if (catalogs.toLong() * page.wireBytes > maxBatchCatalogBytes) {
                        TextContent("", ContentType.Application.Json, HttpStatusCode.BadRequest)
                    } else {
                        TextContent(JsonArray(encoded.map { encodeMessage(it, page) }).toString(), ContentType.Application.Json)
                    }
                }
                else -> body
            }
        }
    }
}

private fun encodeMessage(message: JSONRPCMessage, page: McpProjectEndpointPage): JsonObject {
    val json = McpJson.encodeToJsonElement(JSONRPCMessage.serializer(), message).jsonObject
    if (message !is JSONRPCResponse || message.result !== page.sdkResult) return json
    val result = json.getValue("result").jsonObject
    return JsonObject(json + ("result" to JsonObject(result + ("tools" to page.wireTools))))
}
