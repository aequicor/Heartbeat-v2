package io.github.aequicor.heartbeat.features.mcp.data.protocol

import io.modelcontextprotocol.kotlin.sdk.types.RequestMeta
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.Throws as Throwable

internal object McpWireProtocol {

    const val revision = "2026-07-28"

    val metadata = RequestMeta(buildJsonObject {
        put("io.modelcontextprotocol/protocolVersion", revision)
        put("io.modelcontextprotocol/clientCapabilities", JsonObject(emptyMap()))
    })

    @Throwable(McpWireJsonException.InvalidMessage::class, McpWireRpcException::class)
    fun completeResult(reply: JsonObject): JsonObject {
        if (("result" in reply) == ("error" in reply)) throw McpWireJsonException.InvalidMessage()
        if ("error" in reply) {
            val error = reply["error"] as? JsonObject ?: throw McpWireJsonException.InvalidMessage()
            val code = (error["code"] as? JsonPrimitive)?.intOrNull ?: throw McpWireJsonException.InvalidMessage()
            throw McpWireRpcException(code)
        }
        val result = reply["result"] as? JsonObject ?: throw McpWireJsonException.InvalidMessage()
        if (result["resultType"] != JsonPrimitive("complete")) throw McpWireJsonException.InvalidMessage()
        return result
    }
}
