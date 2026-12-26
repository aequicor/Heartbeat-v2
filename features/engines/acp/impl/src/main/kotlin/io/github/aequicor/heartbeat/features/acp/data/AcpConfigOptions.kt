package io.github.aequicor.heartbeat.features.acp.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
            JsonPrimitive("select") -> withProviderGroups(withOptionNames(option))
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
private fun withOptionNames(parent: JsonObject): JsonObject {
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

private const val ProviderSeparator = '\\'
private const val QualifiedLabelSeparator = " › "

// The ZCode bridge lists the models of every provider in one flat select, each choice qualified
// `providerId\modelId`, and names the providers in `_meta.zcode`. Present them as the groups
// other agents send.
private fun withProviderGroups(option: JsonObject): JsonObject {
    val choices = option["options"] as? JsonArray
    val meta = (option["_meta"] as? JsonObject)?.get("zcode") as? JsonObject
    val groups = if (choices != null && meta != null) providerGroups(option, meta, choices) else null
    return groups?.let { JsonObject(option + ("options" to it)) } ?: option
}

/** Consecutive choices of one provider share a group, so the order of the agent's list survives. */
private fun providerGroups(option: JsonObject, meta: JsonObject, choices: JsonArray): JsonArray? {
    val providers = choices.mapNotNull { (it as? JsonObject)?.providerId() }
    // ACP offers either one flat list or groups, so every choice must name its provider.
    val names = providers.takeIf { it.isNotEmpty() && it.size == choices.size }
        ?.let { providerNames(option, meta, choices, it) }.orEmpty()
    if (names.isEmpty()) return null
    val groups = mutableListOf<Pair<String, MutableList<JsonObject>>>()
    choices.forEachIndexed { index, entry ->
        val choice = entry as JsonObject
        val provider = providers[index]
        val name = names[provider]
        if (groups.lastOrNull()?.first != provider) groups += provider to mutableListOf()
        val label = choice.string("name")
        val prefix = name?.let { "$it$QualifiedLabelSeparator" }
        groups.last().second += if (prefix != null && label != null && label.startsWith(prefix)) {
            // The header already names the provider.
            JsonObject(choice + ("name" to JsonPrimitive(label.substring(prefix.length))))
        } else {
            choice
        }
    }
    return JsonArray(groups.map { (provider, members) ->
        buildJsonObject {
            put("group", provider)
            names[provider]?.let { put("name", it) }
            put("options", JsonArray(members))
        }
    })
}

/** The provider of a `providerId\modelId` choice, or null for a value that names none. */
private fun JsonObject.providerId(): String? {
    val value = string("value") ?: return null
    val separator = value.indexOf(ProviderSeparator)
    return if (separator <= 0) null else value.substring(0, separator)
}

/** `_meta.zcode.providers` names providers, but choices may spell an id the way the runtime does. */
private fun providerNames(
    option: JsonObject,
    meta: JsonObject,
    choices: JsonArray,
    providers: List<String>,
): Map<String, String> {
    val listed = (meta["providers"] as? JsonArray).orEmpty().mapNotNull { entry ->
        val provider = entry as? JsonObject ?: return@mapNotNull null
        val name = provider.string("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        provider.string("id")?.let { it to name }
    }.toMap()
    if (listed.isEmpty()) return mapOf()
    // Choices that share a model id with another provider are labelled `provider › model`.
    val labelled = choices.filterIsInstance<JsonObject>().mapNotNull { choice ->
        val label = choice.string("name") ?: return@mapNotNull null
        val separator = label.indexOf(QualifiedLabelSeparator)
        if (separator <= 0) return@mapNotNull null
        choice.providerId()?.let { it to label.substring(0, separator) }
    }.toMap()
    val current = option.string("currentValue")?.let { value ->
        choices.filterIsInstance<JsonObject>().firstOrNull { it["value"] == JsonPrimitive(value) }?.providerId()
    }
    val currentListed = meta.string("currentProviderId")?.let(listed::get)
    return providers.distinct().mapNotNull { provider ->
        listOfNotNull(
            listed[provider],
            configProviderId(provider)?.let(listed::get),
            labelled[provider],
            currentListed.takeIf { provider == current },
        ).firstOrNull()?.let { provider to it }
    }.toMap()
}

// The bridge's config spells `account:<family>-individual-coding-plan` as `builtin:<family>-coding-plan`.
private fun configProviderId(providerId: String): String? = providerId.takeIf { it.startsWith("account:") }
    ?.removePrefix("account:")
    ?.let { plan ->
        "builtin:" + if (plan.endsWith("-individual-coding-plan")) {
            plan.dropLast("individual-coding-plan".length) + "coding-plan"
        } else {
            plan
        }
    }
