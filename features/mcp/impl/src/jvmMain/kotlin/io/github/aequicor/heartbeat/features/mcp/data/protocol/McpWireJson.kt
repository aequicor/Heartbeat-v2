package io.github.aequicor.heartbeat.features.mcp.data.protocol

import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import java.nio.charset.CharacterCodingException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable

internal object McpWireJson {

    const val maxMessageBytes: Long = 1024 * 1024
    private const val maxNestingDepth = 80

    @Throwable(McpWireJsonException::class)
    fun decode(payload: ByteArray): JsonObject {
        val text = try {
            payload.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw McpWireJsonException.InvalidMessage()
        }
        checkDepth(text)
        return try {
            McpJson.parseToJsonElement(text) as? JsonObject ?: throw McpWireJsonException.InvalidMessage()
        } catch (_: SerializationException) {
            throw McpWireJsonException.InvalidMessage()
        }
    }

    @Throwable(McpWireJsonException.LimitExceeded::class, McpWireJsonException.InvalidMessage::class)
    private fun checkDepth(text: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        for (character in text) {
            if (quoted) {
                when {
                    escaped -> escaped = false
                    character == '\\' -> escaped = true
                    character == '"' -> quoted = false
                }
            } else {
                when (character) {
                    '"' -> quoted = true
                    '{', '[' -> if (++depth > maxNestingDepth) throw McpWireJsonException.LimitExceeded()
                    '}', ']' -> if (--depth < 0) throw McpWireJsonException.InvalidMessage()
                }
            }
        }
    }
}
