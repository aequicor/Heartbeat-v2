package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJson
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJsonException
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCMessage
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCNotification
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCRequest
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okio.BufferedSink
import okio.BufferedSource
import kotlin.Throws as Throwable

internal object McpStdioFrames {

    private val protocol = JsonPrimitive("2.0")
    private const val lineFeed: Byte = 10
    private const val carriageReturn: Byte = 13

    @Throwable(IOException::class)
    fun read(source: BufferedSource): JsonObject? {
        val end = source.indexOf(lineFeed, 0, McpWireJson.maxMessageBytes + 2)
        if (end == -1L) {
            if (source.exhausted()) return null
            if (source.buffer.size > McpWireJson.maxMessageBytes) throw McpWireJsonException.LimitExceeded()
            throw McpWireJsonException.InvalidMessage()
        }
        val hasCarriageReturn = end > 0 && source.buffer[end - 1] == carriageReturn
        val payloadSize = if (hasCarriageReturn) end - 1 else end
        if (payloadSize > McpWireJson.maxMessageBytes) throw McpWireJsonException.LimitExceeded()
        val payload = source.readByteArray(payloadSize)
        source.skip(if (hasCarriageReturn) 2 else 1)
        if (carriageReturn in payload) throw McpWireJsonException.InvalidMessage()
        return McpWireJson.decode(payload).also(::checkServerMessage)
    }

    @Throwable(IOException::class)
    fun write(sink: BufferedSink, message: JSONRPCMessage) {
        if (message !is JSONRPCRequest && message !is JSONRPCNotification) {
            throw McpWireJsonException.InvalidMessage()
        }
        val payload = try {
            McpJson.encodeToString(message).encodeToByteArray()
        } catch (_: SerializationException) {
            throw McpWireJsonException.InvalidMessage()
        }
        if (payload.size > McpWireJson.maxMessageBytes) throw McpWireJsonException.LimitExceeded()
        sink.write(payload)
        sink.writeByte(lineFeed.toInt())
        sink.flush()
    }

    @Throwable(McpWireJsonException.InvalidMessage::class)
    private fun checkServerMessage(message: JsonObject) {
        if (message["jsonrpc"] != protocol) throw McpWireJsonException.InvalidMessage()
        val method = message["method"] as? JsonPrimitive
        val id = message["id"] as? JsonPrimitive
        val hasResult = "result" in message
        val hasError = "error" in message
        val notification = method?.isString == true && method.content.isNotEmpty() &&
            "id" !in message && !hasResult && !hasError
        val response = "method" !in message && (id?.isString == true || id?.longOrNull != null) && hasResult != hasError
        if (!notification && !response) throw McpWireJsonException.InvalidMessage()
    }
}
