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

    /** Only an entire command is executable. JSON quoted inside an explanation stays inert. */
    fun isPlainAnswer(text: String): Boolean {
        val source = text.trimStart()
        if (source.length > MaximumReplyLength || source.isEmpty()) return false
        val command = source.startsWith('{') || source.startsWith("```json", ignoreCase = true)
        return !command && !source.startsWith("[{")
    }

    fun decode(text: String): JsonObject {
        require(text.length <= MaximumReplyLength) { "Слишком большой ответ агента." }
        val source = text.trim()
        require(source.startsWith('{')) { "Ожидается один JSON-объект." }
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
        val expected = ArrayDeque<Char>()
        var count = 0
        for ((position, char) in source.withIndex()) {
            when {
                escaped -> escaped = false
                quoted && char == '\\' -> escaped = true
                char == '"' -> quoted = !quoted
                quoted -> require(char >= ' ') { "Неэкранированный символ в строке." }
                char == ':' -> count++
                char == '[' || char == '{' -> {
                    require(expected.size < MaximumNesting) { "Слишком глубокий JSON." }
                    expected.addLast(if (char == '[') ']' else '}')
                }
                char == ']' || char == '}' -> {
                    val closing = expected.removeLastOrNull()
                    require(closing == char) { "Позиция $position: вместо $char ожидается ${closing ?: "конец JSON"}." }
                }
            }
        }
        require(!quoted) { "В конце JSON не закрыта строка." }
        require(expected.isEmpty()) {
            "Незавершённый JSON. Не хватает ${expected.reversed().joinToString("")}. " +
                "Проверьте закрытие changes перед полями верхнего уровня run и reasons."
        }
        return count
    }

    private fun JsonElement.keyCount(): Int = when (this) {
        is JsonArray -> sumOf { it.keyCount() }
        is JsonObject -> size + values.sumOf { it.keyCount() }
        is JsonPrimitive -> 0
    }
}

internal fun JsonObject.allowOnly(vararg allowed: String) {
    allowOnly(allowed.asList())
}

internal fun JsonObject.allowOnly(allowed: List<String>) {
    val unknown = keys.firstOrNull { it !in allowed } ?: return
    val field = unknown.takeIf { it.length <= 48 && it.all(Char::isLetterOrDigit) }.orEmpty()
    throw IllegalArgumentException("Недоступное поле $field. Допустимые поля: ${allowed.joinToString()}.")
}

internal fun JsonElement.wizardString(): String {
    require(this is JsonPrimitive && isString && '\u0000' !in content) { "Ожидалась текстовая строка." }
    return content
}

internal fun JsonObject.textField(key: String): String? = get(key)?.let {
    require(it is JsonPrimitive && it.isString) { "Поле $key должно быть строкой." }
    it.wizardString()
}

internal fun JsonObject.booleanField(key: String): Boolean? = get(key)?.let {
    require(it is JsonPrimitive && !it.isString) { "Поле $key должно быть логическим значением." }
    requireNotNull(it.booleanOrNull) { "Поле $key должно быть логическим значением." }
}

internal fun JsonElement.wizardObject(): JsonObject =
    requireNotNull(this as? JsonObject) { "Ожидался объект." }

internal fun JsonObject.child(key: String): JsonObject? = get(key)?.let {
    requireNotNull(it as? JsonObject) { "Поле $key должно быть объектом." }
}

internal fun JsonObject.arrayField(key: String): JsonArray? = get(key)?.let {
    requireNotNull(it as? JsonArray) { "Поле $key должно быть списком." }
}

internal fun JsonObject.strings(key: String): List<String>? = arrayField(key)?.map { it.wizardString() }

internal inline fun <reified E : Enum<E>> JsonObject.choice(key: String): E? = textField(key)?.let { name ->
    val choices = enumValues<E>()
    requireNotNull(choices.firstOrNull { it.name == name }) {
        "Допустимые значения поля $key: ${choices.joinToString { it.name }}."
    }
}
