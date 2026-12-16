package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation.Verdict
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation

@Composable
internal fun ComparisonSummary(
    state: SkillState,
    summary: SeriesRecommendation?,
    column: ExecutionVersion?,
    current: Boolean,
    onSelect: (ExecutionVersion) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    if (summary != null) SeriesSummary(summary, column, current, onSelect)
    RunMetrics(state)
    val next = state.continuation
    if (next != null) {
        SkillButton(
            next.label, { onAction(next.action) },
            Modifier.padding(bottom = Layout.Space), primary = true,
        )
    }
}

@Composable
private fun SeriesSummary(
    summary: SeriesRecommendation,
    selected: ExecutionVersion?,
    current: Boolean,
    onSelect: (ExecutionVersion) -> Unit,
) {
    val leader = summary.leader
    Column(
        Modifier.fillMaxWidth().padding(bottom = Layout.PaneGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        val headline = leader?.let { "Лидер среди гипотез · ${it.title}" } ?: "Недостаточно данных для выбора"
        SkillText(headline, Modifier.semantics { heading() }, bold = true, size = 16)
        if (leader != null) SkillText(summary.rating(leader.planned), size = 13, color = Tokens.ComparisonNoteInk)
        if (current) SkillText(summary.advice(), bold = true)
        if (summary.gains.isNotEmpty()) {
            SkillText("Улучшения по критериям ${summary.gains.quoted()}.", size = 13)
        }
        if (summary.declines.isNotEmpty()) {
            SkillText("Снижение по критериям ${summary.declines.quoted()}.", size = 13)
        }
        if (summary.concerns.isNotEmpty()) {
            SkillText("Нужно проверить ${summary.concerns.quoted()}.", size = 13)
        }
        if (leader != null && summary.excluded > 0) {
            SkillText("Вариантов без полной оценки · ${summary.excluded}", size = 13, color = Tokens.ComparisonNoteInk)
        }
        if (leader != null && selected?.key != leader.key) {
            DisableSelection { SkillButton("Показать лидера", { onSelect(leader) }) }
        }
    }
}

private fun List<String>.quoted(): String = joinToString { "«${it.trim()}»" }

private fun SeriesRecommendation.rating(runs: Int): String = buildString {
    score?.let { append("Средняя оценка ${it.levelPoints().replace('.', ',')}%") }
    gain?.let {
        val sign = if (it > 0) "+" else ""
        append(" · $sign${it.levelPoints().replace('.', ',')} п. п. к исходному окружению")
    }
    if (verdict == Verdict.Unconfirmed) {
        append(" · Недостаточно подтверждений")
    } else {
        append(" · Допуск $passed из $runs")
        append(" · Регрессий $regressions")
    }
}

private fun SeriesRecommendation.advice(): String = when (verdict) {
    Verdict.Insufficient -> "Проверьте причины пропусков и повторите запуск."
    Verdict.Unconfirmed -> "Применять рано. Проверьте отчёт и повторите запуск с недостающими проверками."
    Verdict.Failed -> "Применять рано. Исправьте нарушения обязательных условий и повторите проверку."
    Verdict.Regressions -> "Применять рано. Сначала устраните регрессии."
    Verdict.Decline -> "Есть общий прирост, но часть показателей ухудшилась. Проверьте эти изменения."
    Verdict.AlreadyApplied -> "Настройки этой версии уже применены."
    Verdict.CheckBaseline -> "Проверьте исходное окружение, чтобы подтвердить прирост."
    Verdict.KeepBaseline -> "Оставьте исходные настройки. Прироста качества нет."
    Verdict.Repeat -> "Повторите проверку. Одного исполнения недостаточно для подтверждения результата."
    Verdict.CheckTransfer -> "Проверьте навык на независимом сценарии и контрпримере перед применением."
    Verdict.Review -> "Все повторы прошли проверки. Просмотрите изменения перед применением."
}
