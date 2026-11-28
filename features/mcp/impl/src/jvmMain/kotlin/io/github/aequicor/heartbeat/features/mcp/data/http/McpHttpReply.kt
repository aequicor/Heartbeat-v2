package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJson
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireJsonException
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireProtocol
import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireRpcException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource

internal object McpHttpReply {

    const val maxMessageBytes = McpWireJson.maxMessageBytes
    private const val versionError = -32022
    private const val methodNotFound = -32601

    fun decode(response: Response, id: JsonPrimitive, discover: Boolean): JsonObject {
        when (response.code) {
            401 -> throw McpHttpException.AuthorizationRequired(response.challenges())
            in 300..399 -> throw McpHttpException.Redirect()
        }
        val body = response.body
        if (!response.isSuccessful && response.code != 400 && response.code != 404) {
            throw McpHttpException.HttpStatus(response.code)
        }
        val contentType = body.contentType()
        val mediaType = contentType?.let { "${it.type}/${it.subtype}" }
        val source = body.source()
        if (!response.isSuccessful && mediaType != "application/json") {
            throw McpHttpException.HttpStatus(response.code)
        }
        return when (mediaType) {
            "application/json" -> {
                if (source.request(maxMessageBytes + 1)) throw McpHttpException.LimitExceeded()
                val result = decodeMessage(source.readByteArray(), id, discover)
                    ?: throw McpHttpException.InvalidResponse()
                if (!response.isSuccessful) throw McpHttpException.HttpStatus(response.code)
                result
            }
            "text/event-stream" -> readEventStream(source, id, discover)
            else -> throw McpHttpException.InvalidResponse()
        }
    }

    private fun readEventStream(source: BufferedSource, id: JsonPrimitive, discover: Boolean): JsonObject {
        val data = StringBuilder()
        val bytes = Buffer()
        var hasData = false
        var consumed = 0L
        var firstLine = true
        while (!source.exhausted()) {
            val byte = source.readByte()
            if (++consumed > maxMessageBytes) throw McpHttpException.LimitExceeded()
            if (byte != lineFeed && byte != carriageReturn) {
                bytes.writeByte(byte.toInt())
                continue
            }
            if (byte == carriageReturn && source.request(1) && source.buffer[0] == lineFeed) {
                source.skip(1)
                if (++consumed > maxMessageBytes) throw McpHttpException.LimitExceeded()
            }
            var line = decodeUtf8(bytes.readByteArray())
            if (firstLine) {
                line = line.removePrefix("\uFEFF")
                firstLine = false
            }
            if (line.isEmpty()) {
                if (hasData) {
                    val result = decodeMessage(data.toString().encodeToByteArray(), id, discover)
                    if (result != null) return result
                    data.clear()
                    hasData = false
                }
            } else if (line.startsWith("data:") || line == "data") {
                if (hasData) data.append('\n')
                data.append(line.substringAfter(':', "").removePrefix(" "))
                hasData = true
            }
        }
        throw McpHttpException.InvalidResponse()
    }

    private fun decodeUtf8(payload: ByteArray): String = try {
        payload.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        throw McpHttpException.InvalidResponse()
    }

    fun decodeJson(payload: ByteArray): JsonObject = try {
        McpWireJson.decode(payload)
    } catch (_: McpWireJsonException.LimitExceeded) {
        throw McpHttpException.LimitExceeded()
    } catch (_: McpWireJsonException.InvalidMessage) {
        throw McpHttpException.InvalidResponse()
    }

    private fun decodeMessage(payload: ByteArray, id: JsonPrimitive, discover: Boolean): JsonObject? {
        val message = decodeJson(payload)
        if (message["jsonrpc"] != JsonPrimitive("2.0")) throw McpHttpException.InvalidResponse()
        if ("id" !in message && message["method"] is JsonPrimitive &&
            "error" !in message && "result" !in message
        ) return null
        if (message["id"] != id) throw McpHttpException.InvalidResponse()
        return try {
            McpWireProtocol.completeResult(message)
        } catch (_: McpWireJsonException.InvalidMessage) {
            throw McpHttpException.InvalidResponse()
        } catch (failure: McpWireRpcException) {
            if (failure.code == versionError || discover && failure.code == methodNotFound) {
                throw McpHttpException.UnsupportedVersion()
            }
            throw McpHttpException.RpcError(failure.code)
        }
    }

    private const val carriageReturn: Byte = 13
    private const val lineFeed: Byte = 10
}
