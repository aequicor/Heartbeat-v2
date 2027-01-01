package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val ExcerptLines = 6
private const val PercentScale = 100.0

@Composable
internal fun RepeatArticle(
    snapshot: ExecutionSnapshot,
    column: ExecutionVersion,
    result: ExecutionResult,
    changes: ImplementationDiff,
) {
    val rows = column.results.filter { it.hasQuality() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
        Column(Modifier.fillMaxWidth()) { CriterionStrip(snapshot, result) }
        SkillText(abstractText(snapshot, column, result), size = 16)
        FailureNote(result)
        val description = column.hypothesis?.description.orEmpty()
        if (description.isNotBlank()) SkillText(description, size = 16)
        if (result.feedback.isNotBlank()) SkillText(result.feedback, size = 16)
        SkillText("Условия и результаты проверки", bold = true, size = 19)
        if (snapshot.inputs.expected.isNotBlank()) SkillText(snapshot.inputs.expected, size = 16)
        SkillText(interpretGate(snapshot, result), size = 16)
        if (rows.isNotEmpty()) {
            RepeatFigure(rows, result)
            variation(snapshot, rows)?.let { SkillText(it, size = 16) }
        }
        BaselineAnalysis(snapshot, column, result)
        ArticleEvidence(result, if (rows.isEmpty()) 1 else 2)
        result.regressions.forEach { SkillText("Регрессия. $it", size = 16) }
        TechnicalAnalysis(result, changes)
        SkillText("Вывод", bold = true, size = 19)
        SkillText(conclusion(rows, result), size = 16)
    }
}

@Composable
private fun CriterionStrip(snapshot: ExecutionSnapshot, result: ExecutionResult) {
    val authoringInk = Tokens.current
    val scroll = rememberScrollState()
    val unmatched = result.hasUnmatchedFeedback ||
        result.scores.isNotEmpty() && result.scores.size != snapshot.criteria.size
    val scores = result.unmatchedScores.ifEmpty { result.scores }
    val count = if (unmatched) maxOf(scores.size, result.evidence.size) else snapshot.criteria.size
    val labels = listOf("Критерий", "Оценка", "Описание")
    if (unmatched) SkillText("Ответ оценщика без привязки к критериям", bold = true)
    labels.forEachIndexed { row, label ->
        Row(Modifier.fillMaxWidth()
            .background(if (row == 1) authoringInk.SelectionSurface else authoringInk.ControlSurface)) {
            SkillText(label, Modifier.width(Tokens.MatrixEnvironmentMinWidth).padding(Layout.ChromeInset), bold = true)
            Row(Modifier.weight(1f).horizontalScroll(scroll)) {
                repeat(count) { index ->
                    val value = when (row) {
                        0 -> if (unmatched) "№ ${index + 1}" else snapshot.criteria[index]
                        1 -> scores.getOrNull(index)?.levelPoints() ?: "Нет оценки"
                        else -> result.evidence.getOrNull(index)?.takeIf { it.isNotBlank() } ?: "Нет обоснования"
                    }
                    SkillText(value, Modifier.width(Tokens.MatrixCriteriaWidth).padding(Layout.ChromeInset), row != 2)
                }
            }
        }
    }
    if (scroll.maxValue in 1 until Int.MAX_VALUE) {
        HorizontalScrollbar(rememberScrollbarAdapter(scroll),
            Modifier.padding(start = Tokens.MatrixEnvironmentMinWidth))
    }
}

@Composable
private fun RepeatFigure(rows: List<ExecutionResult>, selected: ExecutionResult) {
    val authoringInk = Tokens.current
    Column(Modifier.fillMaxWidth().background(authoringInk.ControlSurface, SkillUi.shape).padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        rows.forEach { row ->
            val quality = checkNotNull(row.quality)
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillText("№ ${row.number}", bold = row == selected)
                Box(Modifier.weight(1f).height(Layout.ChromeInset).background(authoringInk.Canvas)) {
                    Box(Modifier.fillMaxWidth((quality / PercentScale).toFloat().coerceIn(0f, 1f))
                        .height(Layout.ChromeInset)
                        .background(if (row == selected) authoringInk.MatrixMarker else authoringInk.FieldMuted))
                }
                SkillText("${quality.skillPoints()}%", bold = row == selected)
            }
        }
        FigureCaption(1, "Качество по завершённым повторам выбранного варианта")
    }
}

@Composable
internal fun FigureCaption(number: Int, text: String) {
    val authoringInk = Tokens.current
    AuroraText("Рисунок $number — $text", Modifier.fillMaxWidth(),
        style = HbTypography.Body.copy(color = authoringInk.FieldMuted, textAlign = TextAlign.Center))
}

@Composable
private fun TechnicalAnalysis(result: ExecutionResult, changes: ImplementationDiff) {
    SkillText("Технический разбор", bold = true, size = 19)
    val file = changes.files.firstOrNull { it.added + it.removed > 0 }
    if (file == null) SkillText("Нет сопоставимых версий файла для анализа правки.", size = 16)
    else {
        SkillText(technicalEvidence(result, file), size = 16)
        file.lines.filter { it.kind != ' ' }.take(ExcerptLines).forEach {
            SkillCode("${it.kind}${it.text}", it.kind == '+', it.kind == '-')
        }
    }
    result.finalOutcomes.forEach {
        SkillText("${it.summary}. ${it.detail}".trimEnd(), size = 16)
    }
}

@Composable
private fun BaselineAnalysis(snapshot: ExecutionSnapshot, column: ExecutionVersion, result: ExecutionResult) {
    val baseline = snapshot.mean("baseline")
    val quality = result.quality.takeIf { result.restored }
    if (column.hypothesis != null && baseline != null && quality != null) {
        val delta = quality - baseline
        val relation = if (delta > 0) "выше" else "ниже"
        SkillText(if (delta == 0.0) "Результат совпал со средним значением контроля."
            else "В этом повторе качество на ${kotlin.math.abs(delta).skillPoints()} п. п. $relation среднего " +
                "результата исходного окружения. Для оценки эффекта важен разброс внутри каждой группы.", size = 16)
    }
}

@Composable
private fun FailureNote(result: ExecutionResult) {
    val failure = result.displayFailure
    val note = when {
        result.verification == ExecutionResult.Verification.CompileFailed -> "Ошибка сборки · 0%"
        failure == null -> return
        failure.kind == ExecutionResult.Failure.Kind.Cancelled -> "Проверка остановлена"
        else -> "Проверка не завершена · ${failure.stage.label}"
    }
    SkillText(note, bold = true, size = 16)
}

private fun ExecutionResult.hasQuality(): Boolean = restored && review == null && quality != null
