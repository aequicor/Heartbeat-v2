package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MaxPreviewDepth = 16
private const val UnicodeEscapeLength = 6

/**
 * Project only the root message of a streamed reply. A partial string can be displayed but is never
 * executable. The final response still goes through the independent, strict wizard protocol decoder.
 */
internal fun String.assistantMessagePreview(): String {
    val root = skipWhitespace(0)
    if (getOrNull(root) != '{') return ""
    val start = messageStart(root + 1)
    return if (getOrNull(start) == '"') previewString(start + 1) else ""
}

private fun String.messageStart(first: Int): Int {
    var depth = 1
    var index = first
    while (index < length && depth in 1..MaxPreviewDepth) {
        when (this[index]) {
            '{', '[' -> depth++
            '}', ']' -> depth--
            '"' -> {
                val end = stringEnd(index + 1)
                if (getOrNull(end) != '"') break
                val separator = skipWhitespace(end + 1)
                if (depth == 1 && getOrNull(separator) == ':' && isMessageKey(index, end)) {
                    return skipWhitespace(separator + 1)
                }
                index = end
            }
        }
        index++
    }
    return -1
}

private fun String.skipWhitespace(from: Int): Int {
    var cursor = from
    while (cursor < length && this[cursor] in " \t\n\r") cursor++
    return cursor
}

private fun String.isMessageKey(start: Int, end: Int): Boolean {
    val key = substring(start, end + 1)
    return key == "\"message\"" || '\\' in key && try {
        Json.decodeFromString<String>(key) == "message"
    } catch (_: SerializationException) {
        false
    }
}

/** Stop before the closing quote, incomplete escape or incomplete Unicode unit. */
private fun String.stringEnd(from: Int): Int {
    var index = from
    while (index < length && this[index] != '"') {
        val size = when {
            this[index] != '\\' -> 1
            getOrNull(index + 1) == 'u' -> UnicodeEscapeLength
            else -> 2
        }
        if (length - index < size) break
        index += size
    }
    return index
}

private fun String.previewString(from: Int): String {
    val end = stringEnd(from)
    // Close only the value being read and its top-level object. A malformed prefix must not leak a nested value.
    val root = try {
        Json.parseToJsonElement(substring(0, end) + "\"}") as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val text = (root?.get("message") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return ""
    return if (text.lastOrNull()?.isHighSurrogate() == true) text.dropLast(1) else text
}
