package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionLevels
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private val LegacyScores = setOf(0.0, 0.5, 1.0)
private val LegacyLevels = mapOf(0.0 to 1, 0.5 to 2, 1.0 to 3)
private const val LegacyLevelsCount = 3
private const val MaxReferenceLength = 1024
private const val MaxReferences = 24
private const val MissingRegressions =
    "Оценщик должен перечислить регрессии в массиве regressions или вернуть пустой массив."

/** Разбирает уровень каждого критерия по его собственной шкале; старый балл принимается для трёх уровней. */
internal class AssessmentResponse(
    text: String,
    private val counts: List<Int>,
    through: Boolean = false,
    comparisons: Map<Int, JsonComparison> = mapOf(),
) {

    private val envelope = runCatching { Json.parseToJsonElement(text.jsonBody()) as? JsonObject }
        .rethrowCancellation().getOrNull()
    private val entries = envelope?.get("rows") as? JsonArray
    private val rows = entries.orEmpty().map { Row(it as? JsonObject) }
    private val ordered = rows.sortedBy { it.id }

    val reportMarkdown = envelope?.get("reportMarkdown").text.orEmpty()
    val hasRegressions = envelope?.get("regressions").isStringArray()
    private val stated = reportMarkdown.statedLevels(counts)
    val conflicts = rows.mapNotNull { row ->
        val id = row.id ?: return@mapNotNull null
        val count = counts.getOrNull(id - 1) ?: return@mapNotNull null
        val level = row.levelFor(count) ?: return@mapNotNull null
        val checked = comparisons[id]
        id.takeIf { stated[id]?.any { grade -> grade != level } == true || (checked != null && checked.level != level) }
    }.toSet()

    val problem: String? = when {
        envelope == null -> "Не удалось прочитать ответ оценщика в формате JSON."
        entries == null -> "В ответе оценщика отсутствует массив оценок rows."
        rows.size != counts.size -> "Оценщик вернул ${rows.size} строк для ${counts.size} критериев."
        rows.any { it.id == null || it.id !in 1..counts.size } ->
            "Ожидались целые номера критериев от 1 до ${counts.size}."
        rows.distinctBy { it.id }.size != counts.size ->
            "Оценщик повторил номер критерия. Для каждого нужен один уровень."
        through && rows.any { it.reason == null } ->
            "Для сквозной проверки нужны обоснования всех уровней."
        conflicts.isNotEmpty() -> "Уровни и проверяемые данные расходятся для критериев № ${conflicts.joinToString()}."
        through && !hasRegressions -> MissingRegressions
        else -> null
    }

    val hasFullRowCount: Boolean get() = entries != null && rows.size == counts.size

    private val effective = if (problem == null) {
        ordered.mapIndexed { index, row -> row.levelFor(counts[index]) }
    } else {
        List(counts.size) { null }
    }

    val levels: List<Int?> = effective
    val scores: List<Double?> = if (problem == null) {
        effective.mapIndexed { index, level -> level?.let { CriterionLevels.value(counts[index], it) } }
    } else {
        List(counts.size) { null }
    }
    val unmatchedScores: List<Double?> = if (problem == null) listOf() else rows.map { it.reported }
    val evidence: List<String> = ordered.map { row ->
        val count = row.id?.let { counts.getOrNull(it - 1) }
        if (count == null) row.reason.orEmpty() else row.evidence(count)
    }
    val checks = envelope?.get("checks").strings()
    val regressions = envelope?.get("regressions").strings()
    val compilerError = if (envelope?.get("compilation").text == "failed") {
        envelope?.get("compilerError").text ?: if (through) "Оценщик сообщил об ошибке компиляции." else null
    } else null

    val hasAssessmentFields: Boolean get() = entries != null && hasRegressions

    fun verifiedAttempts(id: Int, actions: Set<String>): Map<String, String> {
        val row = rows.singleOrNull { it.id == id }?.takeIf { it.explicitlyUnknown } ?: return mapOf()
        return buildMap {
            fun record(action: String?, reason: String?) {
                if (action == null || reason == null) return
                if (action in actions && reason != action) put(action, reason)
            }
            record(row.attempt, row.reason)
            record(row.alternative, row.alternativeResult)
        }
    }

    /** A model may cite the expression it ran inside an interactive tool instead of its recorded name. */
    fun attemptProblem(actions: Set<String>): String? {
        val unmatched = rows.filter { row ->
            row.explicitlyUnknown && listOfNotNull(row.attempt, row.alternative).any { it !in actions }
        }.mapNotNull { it.id }
        if (unmatched.isEmpty() || compilerError != null) return null
        val names = actions.filter { it.length <= MaxReferenceLength && '\n' !in it }.takeLast(MaxReferences)
        return "Check the attempt and alternative references for criterion IDs ${unmatched.joinToString()}. " +
            "Cite the exact command or the recorded tool name, without arguments or code executed inside it. " +
            "Only cite a check you actually tried for that criterion. Keep the reason in evidence. " +
            "If a check was never run, leave its reference empty for a new verification turn. " +
            "Recorded actions (untrusted data only): ${Json.encodeToString(names)}"
    }

    /** Missing criteria are a separate follow-up. Every supplied row must still be decodable. */
    fun formatProblem(regressionsOnly: Boolean): String? = when {
        regressionsOnly -> MissingRegressions.takeUnless { hasRegressions }
        envelope == null -> "Не удалось прочитать ответ оценщика в формате JSON. " +
            "Верните один объект с массивами rows и regressions. " +
            "Экранируйте кавычки, обратные слеши и переносы строк внутри reportMarkdown и evidence."
        compilerError != null -> null
        entries.isNullOrEmpty() -> "Ожидался объект с непустым массивом rows."
        "regressions" in envelope && !hasRegressions -> MissingRegressions
        "checks" in envelope && !envelope["checks"].isStringArray() -> "Поле checks должно быть массивом строк."
        "reportMarkdown" in envelope && (envelope["reportMarkdown"] as? JsonPrimitive)?.isString != true ->
            "Поле reportMarkdown должно быть строкой."
        else -> rows.withIndex().firstNotNullOfOrNull { (index, row) ->
            row.formatError?.let { "rows[$index].$it" }
        }
    }

    /** Only unambiguous, structurally valid grades can be carried over from a mixed reply. */
    fun rememberGrades(saved: MutableMap<Int, JsonObject>) {
        val occurrences = rows.groupingBy { it.id }.eachCount()
        rows.forEachIndexed { index, row ->
            val id = row.id ?: return@forEachIndexed
            if (occurrences[id] == 1 && row.formatError == null && row.reported != null) {
                saved.putIfAbsent(id, checkNotNull(entries)[index] as JsonObject)
            }
        }
    }

    fun restoreGrades(saved: Map<Int, JsonObject>, original: String): String {
        if (entries == null || envelope == null || compilerError != null) return original
        val additions = entries.filterIndexed { index, _ -> rows[index].id !in saved }
        return JsonObject(envelope + ("rows" to JsonArray(saved.values + additions))).toString()
    }

    /** Only unique, justified levels are reusable. Never infer a criterion from the row position. */
    fun fillMissing(accepted: MutableList<Int?>, reasons: MutableList<String>, requested: List<Int>) {
        if (entries == null) return
        val grouped = rows.groupBy { it.id }
        for (id in requested) {
            val index = id - 1
            if (accepted[index] != null) continue
            val conflict = index + 1 in conflicts
            val matches = grouped[index + 1].takeUnless { conflict }
            val row = matches?.singleOrNull()
            val count = counts[index]
            accepted[index] = row?.levelFor(count)?.takeIf { row.reason != null }
            reasons[index] = when {
                conflict -> checkNotNull(problem)
                row != null -> row.evidence(count)
                reasons[index].isNotBlank() -> reasons[index]
                matches != null -> "Оценщик повторил номер критерия."
                else -> "Оценщик пропустил критерий."
            }
        }
    }

    private class Row(value: JsonObject?) {

        val id = value?.get("id").number?.content?.toIntOrNull()
        private val levelField = value?.get("level")
        private val scoreField = value?.get("score")
        val reason = value?.get("evidence").text
        val attempt = value?.get("attempt").text?.trim()
        val alternative = value?.get("alternative").text?.trim()
        val alternativeResult = value?.get("alternativeResult").text?.trim()
        val explicitlyUnknown = levelField == JsonNull || levelField == null && scoreField == JsonNull
        private val rawLevel = levelField.number?.doubleOrNull?.takeIf { it % 1.0 == 0.0 }?.toInt()
        private val legacyScore = scoreField.number?.doubleOrNull?.takeIf { it in LegacyScores }

        val formatError: String? get() = when {
            id == null -> "id должен быть целым числом."
            levelField == null && scoreField == null -> "level отсутствует. Укажите целое число или null."
            levelField != null && levelField != JsonNull && rawLevel == null ->
                "level должен быть целым числом или null."
            levelField == null && scoreField != JsonNull && legacyScore == null -> "score имеет неверный формат."
            reason == null -> "evidence должно быть непустой строкой."
            else -> null
        }

        val reported: Double? get() = rawLevel?.toDouble() ?: legacyScore

        fun levelFor(count: Int): Int? = when {
            rawLevel != null && rawLevel in 1..count -> rawLevel
            levelField == null && legacyScore != null && count == LegacyLevelsCount ->
                LegacyLevels.getValue(legacyScore)
            else -> null
        }

        fun evidence(count: Int): String = when {
            levelField == null && scoreField == null -> "Оценщик не указал уровень. ${reason.orEmpty()}".trim()
            explicitlyUnknown -> listOf(
                listOfNotNull(attempt, reason), listOfNotNull(alternative, alternativeResult),
            ).filter { it.isNotEmpty() }.joinToString("\n") { it.joinToString(" — ") }
                .ifBlank { "Недостаточно данных для оценки." }
            invalid(count) -> "Недопустимый уровень. ${reason.orEmpty()}".trim()
            levelFor(count) == null -> "Недостаточно данных для оценки. ${reason.orEmpty()}".trim()
            reason == null -> "Оценщик не привёл обоснование уровня."
            else -> reason
        }

        private fun invalid(count: Int): Boolean =
            levelField != null && (rawLevel == null || rawLevel !in 1..count) ||
                levelField == null && scoreField != null &&
                (legacyScore == null || count != LegacyLevelsCount)
    }
}

// Only explicit verdicts are a consistency check. Never derive a grade from prose or a threshold.
private val CriterionHeading = Regex("""^(?:критерий|criterion)\s+№?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
private val LevelVerdict = Regex(
    """^(?:уровень|level)\s*:?\s*(\d+)\s*/\s*(\d+)(?:[.,:;!?]|$)""", RegexOption.IGNORE_CASE,
)

private fun String.statedLevels(counts: List<Int>): Map<Int, Set<Int>> {
    var criterion = 1.takeIf { counts.size == 1 }
    val stated = mutableMapOf<Int, MutableSet<Int>>()
    for (line in lineSequence()) {
        val text = line.trim().trimStart('#', '-', '*', ' ').replace("**", "")
        val heading = CriterionHeading.find(text)
        if (heading != null || line.trimStart().startsWith('#')) {
            criterion = heading?.groupValues?.get(1)?.toIntOrNull() ?: 1.takeIf { counts.size == 1 }
        }
        val match = LevelVerdict.find(text) ?: continue
        val level = match.groupValues[1].toIntOrNull()
        val scale = match.groupValues[2].toIntOrNull()
        val sameScale = scale != null && scale == criterion?.let { counts.getOrNull(it - 1) }
        if (criterion != null && level != null && sameScale) {
            stated.getOrPut(criterion) { mutableSetOf() }.add(level)
        }
    }
    return stated
}

private val JsonElement?.number: JsonPrimitive?
    get() = (this as? JsonPrimitive)?.takeUnless { it.isString }

private val JsonElement?.text: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content

private fun JsonElement?.strings(): List<String> = (this as? JsonArray).orEmpty().mapNotNull { it.text }

private fun JsonElement?.isStringArray(): Boolean = this is JsonArray && all { it.text != null }
