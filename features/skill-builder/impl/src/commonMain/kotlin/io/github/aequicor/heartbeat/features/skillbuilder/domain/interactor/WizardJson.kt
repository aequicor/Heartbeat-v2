package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private const val MaximumReplyLength = 2_097_152
private const val MaximumNesting = 16

/** Parse a whole message. Never promote illustrative JSON inside a Markdown answer to a command. */
internal object WizardJson {

    fun decode(text: String): JsonObject {
        require(text.length <= MaximumReplyLength) { "Слишком большой ответ агента." }
        val source = text.trim()
        require(source.startsWith('{') && source.endsWith('}')) { "Ожидается один JSON-объект." }
        val keys = countKeys(source)
        val value = try {
            Json.parseToJsonElement(source) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        requireNotNull(value) { "Агент вернул некорректный JSON." }
        // JsonObject keeps the last duplicate. Compare counts before and after decoding, including escaped keys.
        require(keys == value.keyCount()) { "В ответе агента есть повторяющиеся поля." }
        return value
    }

    private fun countKeys(source: String): Int {
        var quoted = false
        var escaped = false
        var depth = 0
        var count = 0
        for (char in source) {
            when {
                escaped -> escaped = false
                quoted && char == '\\' -> escaped = true
                char == '"' -> quoted = !quoted
                quoted -> require(char >= ' ') { "Неэкранированный символ в строке." }
                char == ':' -> count++
                char == '[' || char == '{' -> require(++depth <= MaximumNesting) { "Слишком глубокий JSON." }
                char == ']' || char == '}' -> require(--depth >= 0) { "Некорректный JSON." }
            }
        }
        require(!quoted && depth == 0) { "Агент вернул незавершённое предложение." }
        return count
    }

    private fun JsonElement.keyCount(): Int = when (this) {
        is JsonArray -> sumOf { it.keyCount() }
        is JsonObject -> size + values.sumOf { it.keyCount() }
        is JsonPrimitive -> 0
    }
}

internal fun JsonObject.allowOnly(vararg allowed: String) {
    require(keys.all { it in allowed }) { "В предложении есть неизвестные или недоступные поля." }
}

internal fun JsonObject.allowOnly(allowed: List<String>) {
    require(keys.all { it in allowed }) { "В предложении есть неизвестные или недоступные поля." }
}

internal fun JsonElement.wizardString(): String {
    require(this is JsonPrimitive && isString && '\u0000' !in content) { "Ожидалась текстовая строка." }
    return content
}

internal fun JsonObject.textField(key: String): String? = get(key)?.wizardString()

internal fun JsonObject.booleanField(key: String): Boolean? = get(key)?.let {
    require(it is JsonPrimitive && !it.isString) { "Ожидалось логическое значение." }
    requireNotNull(it.booleanOrNull) { "Ожидалось логическое значение." }
}

internal fun JsonElement.wizardObject(): JsonObject =
    requireNotNull(this as? JsonObject) { "Ожидался объект." }

internal fun JsonObject.child(key: String): JsonObject? = get(key)?.wizardObject()

internal fun JsonObject.arrayField(key: String): JsonArray? = get(key)?.let {
    requireNotNull(it as? JsonArray) { "Ожидался список." }
}

internal fun JsonObject.strings(key: String): List<String>? = arrayField(key)?.map { it.wizardString() }

internal inline fun <reified E : Enum<E>> JsonObject.choice(key: String): E? = textField(key)?.let { name ->
    requireNotNull(enumValues<E>().firstOrNull { it.name == name }) { "Неизвестное значение параметра." }
}
