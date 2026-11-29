package io.github.aequicor.heartbeat.features.acp.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun withSupportedConfigOptions(line: String): String {
    if ("\"configOptions\"" !in line) return line
    val message = Json.parseToJsonElement(line) as? JsonObject ?: return line
    val result = message["result"] as? JsonObject
    val params = message["params"] as? JsonObject
    val update = params?.get("update") as? JsonObject
    val payload = result ?: update ?: return line
    val configs = payload["configOptions"] as? JsonArray ?: return line
    val normalized = JsonArray(configs.mapNotNull { entry ->
        val option = entry as? JsonObject ?: return@mapNotNull null
        when (option["type"]) {
            JsonPrimitive("select") -> withOptionNames(option)
            JsonPrimitive("boolean") -> option
            else -> null
        }
    })
    if (normalized == configs) return line
    val fixed = JsonObject(payload + ("configOptions" to normalized))
    return if (result != null) JsonObject(message + ("result" to fixed)).toString()
    else JsonObject(message + ("params" to JsonObject(requireNotNull(params) + ("update" to fixed)))).toString()
}

// The ACP SDK requires a name before it will decode a select choice.
private fun withOptionNames(parent: JsonObject): JsonElement {
    val options = parent["options"] as? JsonArray ?: return parent
    return JsonObject(parent + ("options" to JsonArray(options.map { item ->
        val option = item as? JsonObject ?: return@map item
        val value = option["value"] as? JsonPrimitive
        when {
            "group" in option -> withOptionNames(option)
            value?.isString == true && (option["name"] == null || option["name"] == JsonNull) ->
                JsonObject(option + ("name" to value))
            else -> item
        }
    })))
}
