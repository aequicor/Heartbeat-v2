package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

private val NumberShape = Regex("""-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")

private fun JsonElement.number(key: String): JsonPrimitive {
    require(this is JsonPrimitive && !isString && NumberShape.matches(content)) { "Поле $key должно быть числом." }
    return this
}

internal fun JsonObject.integerField(key: String): Int? = get(key)?.let {
    requireNotNull(it.number(key).intOrNull) { "Поле $key должно быть целым числом." }
}

internal fun JsonObject.nullableInt(key: String, previous: Int?): Int? = when (get(key)) {
    null -> previous
    JsonNull -> null
    else -> integerField(key)
}

internal fun JsonObject.weightField(): Double? = get("weight")?.let {
    requireNotNull(it.number("weight").doubleOrNull) { "Проверьте вес критерия." }
}
