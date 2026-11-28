package io.github.aequicor.heartbeat.features.mcp.data.http

import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal object McpHttpToolHeaders {

    private const val maxSafeInteger = 9_007_199_254_740_991L
    private val headerToken = Regex("[!#\$%&'*+.^_`|~0-9A-Za-z-]+")
    private val parameterTypes = setOf("string", "integer", "boolean")

    fun accepts(schema: JsonObject): Boolean = try {
        bindings(schema)
        true
    } catch (_: McpHttpException.InvalidHeader) {
        false
    }

    fun values(schema: JsonObject, arguments: JsonObject): Map<String, String> = buildMap {
        for (binding in bindings(schema)) {
            var value: JsonElement? = arguments
            for (name in binding.path) {
                value = (value as? JsonObject)?.get(name)
                if (value == null) break
            }
            if (value == null) continue
            val text = formatValue(binding.parameterType, value)
            put("Mcp-Param-${binding.name}", encodeValue(text))
        }
    }

    fun encodeValue(value: String): String =
        if (value == value.trim() && value.all { it in ' '..'~' || it == '\t' } && !value.startsWith("=?base64?")) {
            value
        } else {
            "=?base64?${Base64.getEncoder().encodeToString(value.encodeToByteArray())}?="
        }

    private fun bindings(schema: JsonObject): List<Binding> {
        val names = mutableSetOf<String>()
        return buildList { collect(schema, emptyList(), names, this) }
    }

    private fun collect(
        node: JsonElement,
        path: List<String>?,
        names: MutableSet<String>,
        bindings: MutableList<Binding>,
    ) {
        when (node) {
            is JsonArray -> node.forEach { collect(it, null, names, bindings) }
            is JsonObject -> for ((key, value) in node) {
                when {
                    key == "x-mcp-header" -> {
                        val name = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                        val type = (node["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                        if (path.isNullOrEmpty() || name == null || !headerToken.matches(name) ||
                            type !in parameterTypes || !names.add(name.lowercase())
                        ) throw McpHttpException.InvalidHeader()
                        bindings.add(Binding(name, path, requireNotNull(type)))
                    }
                    key == "properties" && path != null && value is JsonObject -> {
                        for ((name, child) in value) collect(child, path + name, names, bindings)
                    }
                    else -> collect(value, null, names, bindings)
                }
            }
            is JsonPrimitive -> Unit
        }
    }

    private fun formatValue(type: String, value: JsonElement): String {
        val primitive = value as? JsonPrimitive ?: throw McpHttpException.InvalidHeader()
        if (primitive == JsonNull) throw McpHttpException.InvalidHeader()
        return when (type) {
            "string" -> primitive.takeIf { it.isString }?.content
            "boolean" -> primitive.takeIf { !it.isString && it.content in setOf("true", "false") }?.content
            "integer" -> primitive.takeUnless { it.isString }?.content?.toLongOrNull()
                ?.takeIf { it in -maxSafeInteger..maxSafeInteger }?.toString()
            else -> null
        } ?: throw McpHttpException.InvalidHeader()
    }

    private data class Binding(val name: String, val path: List<String>, val parameterType: String)
}
