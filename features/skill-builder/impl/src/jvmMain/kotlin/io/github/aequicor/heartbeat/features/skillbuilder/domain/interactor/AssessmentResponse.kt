package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private val ValidScores = setOf(0.0, 0.5, 1.0)

/** Parse each field independently so a malformed row cannot discard the report or compiler diagnostics. */
internal class AssessmentResponse(text: String, count: Int) {

    private val envelope = runCatching { Json.parseToJsonElement(text.jsonBody()) as? JsonObject }
        .rethrowCancellation().getOrNull()
    private val entries = envelope?.get("rows") as? JsonArray
    private val rows = entries.orEmpty().map { Row(it as? JsonObject) }

    val problem: String? = when {
        envelope == null -> "Не удалось прочитать ответ оценщика в формате JSON."
        entries == null -> "В ответе оценщика отсутствует массив оценок rows."
        rows.size != count -> "Оценщик вернул ${rows.size} строк для $count критериев."
        rows.any { it.id == null || it.id !in 1..count } -> "Ожидались целые номера критериев от 1 до $count."
        rows.distinctBy { it.id }.size != count -> "Оценщик повторил номер критерия. Для каждого нужен один балл."
        else -> null
    }

    // Only a complete, unambiguous set may be indexed by the frozen criteria.
    private val ordered = if (problem == null) rows.sortedBy { it.id } else rows
    val scores = if (problem == null) ordered.map { it.score } else List(count) { null }
    val unmatchedScores = if (problem == null) listOf() else rows.map { it.reported }
    val evidence = ordered.map { it.evidence }
    val reportMarkdown = envelope?.get("reportMarkdown").text.orEmpty()
    val checks = envelope?.get("checks").strings()
    val regressions = envelope?.get("regressions").strings()
    val compilerError = envelope?.get("compilerError").text?.takeIf { envelope?.get("compilation").text == "failed" }

    private class Row(value: JsonObject?) {

        val id = value?.get("id").number?.content?.toIntOrNull()
        private val field = value?.get("score")
        private val reason = value?.get("evidence").text
        val reported = field.number?.doubleOrNull?.takeIf { it in ValidScores }
        val score = reported?.takeIf { reason != null }
        val evidence = when {
            field == null -> "Оценщик не указал балл. ${reason.orEmpty()}".trim()
            field == JsonNull -> reason ?: "Недостаточно данных для оценки."
            reported == null -> "Недопустимый балл. Ожидалось 0, 0.5 или 1. ${reason.orEmpty()}".trim()
            reason == null -> "Оценщик не привёл обоснование балла."
            else -> reason
        }
    }
}

private val JsonElement?.number: JsonPrimitive?
    get() = (this as? JsonPrimitive)?.takeUnless { it.isString }

private val JsonElement?.text: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content

private fun JsonElement?.strings(): List<String> = (this as? JsonArray).orEmpty().mapNotNull { it.text }
