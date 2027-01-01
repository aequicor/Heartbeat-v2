package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun RepeatOutcome(
    state: SkillState,
    result: ExecutionResult,
    onAction: (SkillAction) -> Unit,
    onNewSeries: (() -> Unit)?,
) {
    val authoringInk = Tokens.current
    val title = when (result.review) {
        Review.Kept -> "Серия завершена"
        Review.Skipped, Review.Editing -> "Оценка пропущена"
        else -> "Отчёт сохранён"
    }
    Column(
        Modifier.fillMaxWidth().background(authoringInk.QueueSurface)
            .padding(horizontal = Tokens.QueueCardPadding, vertical = Tokens.QueueReviewInset),
        verticalArrangement = Arrangement.spacedBy(Tokens.HeaderRowGap),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
            SkillText(title, bold = true, color = authoringInk.QueueText)
            OutcomeDescription(state, result)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Tokens.NavigationActionGap),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            if (result.review == null) {
                QueueButton("Открыть отчёт", {
                    onAction(SkillAction.Navigate(SkillState.Step.Comparison, result.id))
                }, primary = true, icon = HbIconGlyph.Document)
            }
            if (onNewSeries != null) QueueButton("Новая серия", onNewSeries, icon = HbIconGlyph.Retry)
        }
    }
}

@Composable
private fun OutcomeDescription(state: SkillState, result: ExecutionResult) {
    val authoringInk = Tokens.current
    val gap = result.assessmentGap()
    val count = state.run?.rubric?.criteria?.size ?: result.scores.size
    val description = when {
        result.review == Review.Kept -> "Изменения оставлены в исходном проекте."
        result.review != null -> "Ответ исполнителя сохранён без балла. Проект восстановлен."
        result.displayFailure != null -> result.displayFailure?.message.orEmpty()
        result.verification == ExecutionResult.Verification.CompileFailed -> "Сборка не прошла."
        gap != null -> return AssessmentIssue(state, result, gap)
        count == 1 -> "Оценён 1 из 1 критерия."
        count > 1 -> "Оценено ${result.scores.count { it != null }} из $count критериев."
        else -> return
    }
    SkillText(description, size = 13, color = authoringInk.QueueSecondary)
}

@Composable
private fun AssessmentIssue(state: SkillState, row: ExecutionResult, gap: String) {
    val authoringInk = Tokens.current
    var expanded by remember(row.id) { mutableStateOf(false) }
    val criteria = state.run?.rubric?.criteria.orEmpty()
    val missing = criteria.indices.filter { row.scores.getOrNull(it) == null }
    if (missing.isEmpty()) {
        SkillText(gap, color = authoringInk.QueueSecondary, size = 12)
    } else {
        RuleDisclosure("$gap · Почему?", expanded) { expanded = !expanded }
        if (expanded) {
            missing.forEach { index ->
                SkillText("${index + 1}. ${criteria[index].title}", bold = true, size = 13)
                val reason = row.evidence.getOrNull(index).orEmpty().ifBlank { "Оценщик не указал причину." }
                SkillText(reason, Modifier.padding(bottom = Layout.Space), size = 13,
                    color = authoringInk.QueueSecondary)
            }
        }
    }
}
