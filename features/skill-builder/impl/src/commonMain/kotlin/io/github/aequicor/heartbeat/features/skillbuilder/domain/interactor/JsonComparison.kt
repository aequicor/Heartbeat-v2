package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

private const val ThreeLevels = 3
private const val MaxInputSize = 32_000
private const val MaxDelimiters = 128
private const val MaxSequenceDetails = 64
private const val MaxExactInteger = 1_000_000_000_000L
private val CountLabels = listOf(
    setOf("0", "нет", "ноль", "ни", "none", "no", "zero"),
    setOf("1", "один", "одна", "одно", "one"),
    setOf("2", "два", "две", "two"),
    setOf("3", "три", "three"),
    setOf("4", "четыре", "four"),
    setOf("5", "пять", "five"),
)
private val FieldName = Regex("""[\p{L}_][\p{L}\d_]*""")

/** Corroborate explicit, mechanical scales only. Checks can dispute a grade, never supply a missing one. */
internal data class JsonComparison(val level: Int, val observation: String)

internal fun ExecutionSnapshot.jsonChecks(response: String): Map<Int, JsonComparison> {
    val reference = inputs.expected
    val raw = response.trim()
    val expected = reference.singleObject()
    val actual = raw.singleObject()
    val invalid = expected == null || actual == null
    if (invalid || reference.redactSecrets() != reference || raw.redactSecrets() != raw) {
        return mapOf()
    }
    return buildMap {
        rubric.criteria.forEachIndexed { index, criterion ->
            if (criterion.levels.size !in Criterion.MinLevels..Criterion.MaxLevels) return@forEachIndexed
            val fields = FieldName.findAll(criterion.description).map { it.value }.filter { it in expected }.toSet()
            val key = fields.singleOrNull()
            val check = when {
                criterion.checksSingleLineObject(expected) -> formatCheck(raw, actual, expected)
                key == null || key !in actual -> null
                else -> criterion.compareField(key, expected, actual)
            }
            if (check != null) put(index + 1, check)
        }
    }
}

private fun Criterion.compareField(key: String, expected: JsonObject, actual: JsonObject): JsonComparison? {
    val target = expected.getValue(key)
    val value = actual.getValue(key)
    val rule = description.lowercase()
    val middle = levels.getOrNull(1)?.lowercase() ?: return null
    return when {
        target is JsonArray && value is JsonArray -> arrayCheck(key, target, value)
        target is JsonPrimitive && value is JsonPrimitive && levels.size == ThreeLevels &&
            rule.contains(target.toString()) && levels.last().contains(target.toString()) &&
            levels.first().lowercase().mentions("более чем на 1", "more than 1") -> {
            compareDistance(key, middle, target, value)
        }
        else -> null
    }
}

private fun compareDistance(
    key: String,
    middle: String,
    target: JsonPrimitive,
    value: JsonPrimitive,
): JsonComparison? {
    val number = target.exactInteger()
    val reported = value.exactInteger()
    if (number == null || reported == null) return null
    val neighbors = Regex("""-?\d+""").findAll(middle).map { it.value.toLongOrNull() }.toSet()
    return if (neighbors == setOf(number - 1, number + 1)) {
        val distance = abs(number - reported)
        JsonComparison(ThreeLevels - distance.coerceAtMost(2).toInt(), "$key absolute difference = $distance")
    } else null
}

private val Criterion.checksOrder: Boolean
    get() = levels.size == ThreeLevels && levels.last().lowercase().mentions("точн", "exact") &&
        levels.first().lowercase().mentions("отлича", "different", "missing") &&
        levels[1].lowercase().mentions("те же", "same ") &&
        levels[1].lowercase().mentions("другом порядке", "different order", "reordered")

private val JsonArray.onlyUnquotedPrimitives: Boolean
    get() = all { it is JsonPrimitive && !it.isString }

private fun Criterion.countsItems(target: JsonArray): Boolean =
    levels.size == target.size + 1 && levels.indices.all { index ->
        val first = levels[index].trim().lowercase().substringBefore(' ')
        first in CountLabels[index] || index == levels.lastIndex && first in setOf("все", "all")
    }

private fun Criterion.arrayCheck(key: String, target: JsonArray, value: JsonArray): JsonComparison? {
    val rule = description.lowercase()
    val sameTarget = target.onlyUnquotedPrimitives &&
        target.toString() in description.replace(" ", "")
    val count = countsItems(target)
    return when {
        sameTarget && checksOrder -> sequenceCheck(key, target, value)
        count && sameTarget && rule.mentions("по индексу", "by index", "by position") -> {
            val indices = target.indices.filter { target[it] == value.getOrNull(it) }
            JsonComparison(indices.size + 1, "$key equal positions = ${indices.size}, zero-based indices $indices")
        }
        count && rule.mentions("точных", "exact") && rule.mentions("один раз", "once", "distinct") &&
            target.toSet().size == target.size && target.all { it is JsonPrimitive && it.content in description } -> {
            val matches = target.toSet().intersect(value.toSet())
            val matched = JsonArray(matches.toList())
            JsonComparison(matches.size + 1, "$key distinct exact matches = ${matches.size} $matched")
        }
        else -> null
    }
}

private fun sequenceCheck(key: String, target: JsonArray, value: JsonArray): JsonComparison {
    val expected = target.groupingBy { it }.eachCount()
    val actual = value.groupingBy { it }.eachCount()
    val same = expected == actual
    val exact = target == value
    val level = when {
        exact -> ThreeLevels
        same -> 2
        else -> 1
    }
    val observation = buildString {
        append("$key same items including multiplicities = $same, exact sequence = $exact")
        if (!exact && target.size <= MaxSequenceDetails) {
            val common = expected.keys.filter { it in actual }
            val aligned = target.indices.filter { target[it] == value.getOrNull(it) }
            append(", distinct values in both arrays regardless of position = ${JsonArray(common)}")
            append(", values at matching positions = ${JsonArray(aligned.map { target[it] })}")
            append(", matching zero-based indices = $aligned")
        }
    }
    return JsonComparison(level, observation)
}

private fun Criterion.checksSingleLineObject(expected: JsonObject): Boolean {
    if (levels.size != ThreeLevels) return false
    val full = levels.last().lowercase()
    val partial = levels[1].lowercase()
    val keys = FieldName.findAll(levels.last()).map { it.value }.toSet()
    return "json" in full && full.mentions("одной строке", "single line", "single-line", "one line") &&
        full.mentions("без лишних", "no extra", "exactly") &&
        expected.isNotEmpty() && keys.containsAll(expected.keys) &&
        partial.mentions("лишние", "extra") && partial.mentions("текст", "text", "markdown")
}

private fun formatCheck(raw: String, actual: JsonObject, expected: JsonObject): JsonComparison {
    val oneLine = raw.startsWith('{') && raw.endsWith('}') && '\n' !in raw && '\r' !in raw
    val complete = actual.keys.containsAll(expected.keys)
    val exact = actual.keys == expected.keys
    val level = when {
        !complete -> 1
        oneLine && exact -> ThreeLevels
        else -> 2
    }
    return JsonComparison(level, "all keys = $complete, exact keys = $exact, single-line object alone = $oneLine")
}

private fun String.mentions(vararg alternatives: String) = alternatives.any { it in this }

private fun JsonPrimitive.exactInteger(): Long? =
    longOrNull?.takeIf { !isString && it in -MaxExactInteger..MaxExactInteger }

// Do not guess which example to use when the response or the reference contains multiple objects.
private fun String.singleObject(): JsonObject? {
    if (length > MaxInputSize || count { it == '{' || it == '[' } > MaxDelimiters) return null
    val start = indexOf('{')
    val end = lastIndexOf('}')
    return if (start < 0 || end <= start) null else try {
        Json.parseToJsonElement(substring(start, end + 1)) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }
}
