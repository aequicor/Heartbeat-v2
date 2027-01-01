@file:Suppress("TooManyFunctions") // The assessment table and its formatting helpers form one unit.

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionLevels
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import java.util.Locale
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val TableSize = 13
private const val ColumnCount = 3
private const val ScoreWeight = 0.48f
private const val ReasonWeight = 2.25f

internal fun Double.skillPoints(): String = skillNumber().replace('.', ',')

internal fun Double.levelPoints(): String =
    String.format(Locale.ROOT, "%.2f", this).trimEnd('0').trimEnd('.').replace('.', ',')

internal fun Gate.label(): String = when (this) {
    Gate.Passed -> "допуск пройден"
    Gate.Failed -> "допуск не пройден"
    Gate.Undetermined -> "допуск не определён"
}

internal fun ExecutionResult.criterionScore(index: Int, count: Int): Double? {
    if (hasUnmatchedFeedback || scores.size != count) return null
    return scores.getOrNull(index)?.takeIf { it in 0.0..1.0 }
}

@Suppress("CyclomaticComplexMethod") // One pass over the table rows; each branch adds one row.
internal fun ExecutionSnapshot.assessmentValues(column: ExecutionVersion): List<String> = buildList {
    val completedRows = column.results.filter { it.restored }
    val results = completedRows.filter { it.review == null }
    val average = mean(column)
    val known = average != null
    if (completed < planned) add("${completedRows.size}/${column.planned}")
    val points = criteria.indices.map { results.criterionTotal(it, criteria.size) }
    points.forEach { value -> add(value?.let { "${it.levelPoints()}/${results.size}" } ?: "—") }
    val maximum = criteria.size * results.size
    val validated = known && points.none { it == null }
    val passed = results.sumOf { it.scores.count { value -> value == 1.0 } }
    add(if (validated) "${points.filterNotNull().sum().levelPoints()}/$maximum" else "—")
    add(if (validated) "$passed/$maximum" else "—")
    val regressions = results.sumOf { it.regressions.size }
    add(if (known || regressions > 0) regressions.toString() else "—")
    val successful = results.count {
        it.quality == 100.0 && it.regressions.isEmpty() && (it.gate == null || it.gate == Gate.Passed)
    }
    add(if (known) "$successful/${results.size}" else "—")
    val gates = results.map { it.gate }
    add(
        when {
            results.isEmpty() || gates.any { it == null || it == Gate.Undetermined } -> "—"
            else -> "${gates.count { it == Gate.Passed }}/${results.size}"
        },
    )
    val values = qualityValues(results, average)
    if (completedRows.size == results.size) addAll(values) else {
        add(values.first())
        add("${values.last()} · оценено ${results.count { it.quality != null }} из ${column.planned}")
    }
    if (!inputs.skipBaseline) add(gainText(average, mean("baseline").takeIf { column.hypothesis != null }))
    if (inputs.hasThroughHypotheses) add(gainText(average, previousVersion(column)?.let(::mean)))
}

private fun List<ExecutionResult>.criterionTotal(index: Int, criteria: Int): Double? {
    val points = mapNotNull { it.criterionScore(index, criteria) }
    return points.takeIf { it.isNotEmpty() && it.size == size }?.sum()
}

private fun qualityValues(
    results: List<ExecutionResult>,
    mean: Double?,
): List<String> {
    val quality = if (mean != null) results.mapNotNull { it.quality } else listOf()
    val range = quality.takeIf { it.isNotEmpty() }?.let {
        if (it.min() == it.max()) "${it.min().skillPoints()}%"
        else "${it.min().skillPoints()}–${it.max().skillPoints()}%"
    }
    return listOf(range ?: "—", mean?.let { "${it.skillPoints()}%" } ?: "—")
}

internal fun ExecutionSnapshot.repeatValues(single: ExecutionVersion): List<String> = buildList {
    val row = single.results.singleOrNull()?.takeIf { it.restored && it.review == null }
    val quality = mean(single)
    criteria.indices.forEach { add(row?.criterionScore(it, criteria.size)?.levelPoints() ?: "—") }
    add(row?.gate?.label() ?: "—")
    add(quality?.let { "${it.skillPoints()}%" } ?: "—")
    if (!inputs.skipBaseline) add(gainText(quality, mean("baseline").takeIf { single.hypothesis != null }))
    if (inputs.hasThroughHypotheses) add(gainText(quality, previousVersion(single)?.let(::mean)))
}

private fun gainText(value: Double?, reference: Double?): String {
    if (value == null || reference == null) return "—"
    val gain = value - reference
    return "${if (gain > 0) "+" else ""}${gain.skillPoints()} п.п."
}

@Composable
internal fun AssessmentLegend() {
    val authoringInk = Tokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        SkillText(
            "Уровень даёт от 0 до 1 балла. Вес задаёт вклад критерия в итог. " +
                "Для допуска нужно пройти каждый обязательный порог и все проверки.",
            size = TableSize, color = authoringInk.ComparisonNoteInk,
        )
        SkillText(
            "Оценка = сумма (вес × балл) / сумма весов × 100%. Прочерк означает, что данных недостаточно. " +
                "Сначала сравниваем допуск и регрессии, затем результат независимых проверок, средний балл " +
                "и худший повтор. При равенстве предпочтение получает более ранняя версия.",
            size = TableSize, color = authoringInk.ComparisonNoteInk,
        )
    }
}

@Composable
@Suppress("CyclomaticComplexMethod") // Rows differ only by the source of the label and the score.
internal fun SkillAssessment(result: ExecutionResult, criteria: List<String>, rubric: Rubric? = null) {
    val authoringInk = Tokens.current
    if (result.review != null) {
        SkillText(result.assessmentGap() ?: "Ручная проверка", bold = true)
        if (result.feedback.isNotBlank()) SkillText(result.feedback, size = TableSize)
        return
    }
    val failure = result.displayFailure
    val unfinished = failure == null && !result.restored
    if ((failure != null || unfinished) && result.scores.none { it != null }) {
        SkillText("Оценка по критериям", Modifier.semantics { heading() }, bold = true)
        val reason = when {
            unfinished -> "повтор не завершён"
            failure?.kind == ExecutionResult.Failure.Kind.Interrupted -> "причина не сохранилась в этой версии"
            failure != null -> "проверка прервана на этапе «${failure.stage.label}»"
            else -> "повтор не завершён"
        }
        val advice = when {
            unfinished -> "Дождитесь завершения повтора или перезапустите серию, чтобы получить доказательства."
            failure?.stage == ExecutionResult.Failure.Stage.Evaluate && result.assessmentReady ->
                "Продолжите оценку сохранённого результата без повторного запуска исполнителя."
            else -> "Повторите запуск, чтобы получить доказательства."
        }
        SkillText(
            "Критерии не оценены: $reason. $advice",
            size = TableSize, color = authoringInk.QueueStatusInk,
        )
        return
    }
    val unmatched = result.hasUnmatchedFeedback || result.scores.isNotEmpty() && result.scores.size != criteria.size
    val scores = if (unmatched) result.unmatchedScores.ifEmpty { result.scores } else result.scores
    val count = if (unmatched) maxOf(scores.size, result.evidence.size) else (rubric?.criteria?.size ?: criteria.size)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillText("Оценка по критериям", Modifier.semantics { heading() }, bold = true)
        AssessmentTotal(result, count, unmatched)
        if (unmatched) SkillText("Ответ оценщика без привязки к критериям", bold = true, size = TableSize)
        Column(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(count + 1, ColumnCount) }) {
            AssessmentRow(0, if (unmatched) "Строка" else "Критерий", "Оценка", "Обоснование")
            repeat(count) { index ->
                val criterion = rubric?.criteria?.getOrNull(index)
                val label = when {
                    unmatched -> "№ ${index + 1}"
                    criterion != null -> "${index + 1}. ${criterion.title}${criterion.meta()}"
                    else -> "${index + 1}. ${criteria.getOrNull(index).orEmpty()}"
                }
                val score = when {
                    unmatched -> scores.getOrNull(index)?.levelPoints()
                    criterion != null -> result.levels.getOrNull(index)?.let { level ->
                        "${CriterionLevels.value(criterion.levels.size, level).levelPoints()} · " +
                            CriterionLevels.label(criterion.levels.size, level)
                    } ?: result.scores.getOrNull(index)?.levelPoints()
                    else -> result.criterionScore(index, count)?.levelPoints()
                } ?: "Нет оценки"
                val detail = result.evidence.getOrNull(index).orEmpty().trim()
                AssessmentRow(index + 1, label, score, detail.ifBlank { "Оценщик не указал причину." })
            }
        }
    }
}

private fun Criterion.meta(): String = buildString {
    append(" · вес ×${weight.levelPoints()}")
    gate?.let { append(" · допуск $it/${levels.size}") }
}

/** Completion of a repeat confirms restoration, even when the evaluator left some levels unknown. */
internal fun ExecutionResult.assessmentGap(): String? = when {
    review == ExecutionResult.Review.Skipped -> "Оценка пропущена"
    review == ExecutionResult.Review.Editing -> "Доработка без оценки"
    review == ExecutionResult.Review.Kept -> "Изменения сохранены"
    quality != null || displayFailure != null -> null
    verification == ExecutionResult.Verification.Unavailable || hasUnmatchedFeedback -> "Оценка недоступна"
    scores.isEmpty() -> "Нет оценки"
    scores.any { it == null } -> "Оценено ${scores.count { it != null }} из ${scores.size}"
    else -> "Нет оценки"
}

private fun ExecutionResult.missingLevels(count: Int): String {
    val missing = (0 until count).filter { scores.getOrNull(it) == null }
    if (missing.isEmpty()) return "Недостаточно данных для расчёта."
    val numbers = missing.joinToString(", ") { (it + 1).toString() }
    val gap = if (missing.size == 1) "оценки по критерию" else "оценок по критериям"
    return "Оценено ${count - missing.size} из $count. Для итогового балла не хватает $gap № $numbers."
}

@Composable
private fun AssessmentTotal(result: ExecutionResult, count: Int, unmatched: Boolean) {
    val authoringInk = Tokens.current
    val percentage = result.quality
    val text = when {
        result.review != null -> result.assessmentGap() ?: "Ручная проверка"
        result.verification == ExecutionResult.Verification.CompileFailed -> "Ошибка сборки · 0%"
        unmatched -> "Ответ не совпал с набором критериев. Итог не рассчитан."
        result.verification == ExecutionResult.Verification.Unavailable ->
            "Оценка недоступна. Подробности на шаге «Исполнение»."
        percentage == null || count == 0 -> result.missingLevels(count)
        result.gate == null -> "Взвешенная оценка · ${percentage.skillPoints()}%"
        else -> "Взвешенная оценка · ${percentage.skillPoints()}% · ${result.gate?.label()}"
    }
    SkillText(text, size = TableSize, color = authoringInk.QueueStatusInk)
}

@Composable
private fun AssessmentRow(index: Int, criterion: String, points: String, reason: String) {
    val authoringInk = Tokens.current
    val header = index == 0
    val tint = if (header) Modifier.background(authoringInk.ControlSurface) else Modifier
    Column(
        Modifier.fillMaxWidth().then(tint).padding(Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillText(criterion, Modifier.weight(1f).assessmentCell(index, 0), header, TableSize)
            SkillText(points, Modifier.weight(ScoreWeight).assessmentCell(index, 1), true, TableSize)
            SkillText(reason, Modifier.weight(ReasonWeight).assessmentCell(index, 2), header, TableSize)
        }
    }
    SkillComparisonDivider()
}

private fun Modifier.assessmentCell(row: Int, column: Int): Modifier = semantics {
    if (row == 0) heading()
    collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
}
