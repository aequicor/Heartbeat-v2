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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation.Verdict
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun ComparisonSummary(
    state: SkillState,
    summary: SeriesRecommendation?,
    column: ExecutionVersion?,
    current: Boolean,
    onSelect: (ExecutionVersion) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val snapshot = state.run
    if (summary != null && snapshot != null) SeriesSummary(snapshot, summary, column, current, onSelect)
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
    snapshot: ExecutionSnapshot,
    summary: SeriesRecommendation,
    selected: ExecutionVersion?,
    current: Boolean,
    onSelect: (ExecutionVersion) -> Unit,
) {
    val authoringInk = Tokens.current
    val leader = summary.leader
    Column(
        Modifier.fillMaxWidth().padding(bottom = Layout.PaneGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        val headline = leader?.let { "Лидер среди гипотез · ${it.title}" } ?: "Недостаточно данных для выбора"
        SkillText(headline, Modifier.semantics { heading() }, bold = true, size = 16)
        if (leader != null) SkillText(summary.rating(leader.planned), size = 13, color = authoringInk.ComparisonNoteInk)
        if (current) SkillText(summary.advice(), bold = true)
        if (leader != null) {
            snapshot.reasons(leader, summary.verdict).forEach { SkillText(it, size = 13) }
        }
        if (summary.gains.isNotEmpty()) SkillText("↑ Лучше · ${summary.gains.quoted()}", size = 13)
        if (summary.declines.isNotEmpty()) SkillText("↓ Хуже · ${summary.declines.quoted()}", size = 13)
        if (leader != null) ConcernScores(snapshot, leader, summary.concerns)
        if (leader != null && summary.excluded > 0) {
            SkillText("Вариантов без полной оценки · ${summary.excluded}", size = 13,
                color = authoringInk.ComparisonNoteInk)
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
    if (verdict != Verdict.Unconfirmed) {
        append(" · Допуск $passed из $runs")
        append(" · Регрессий $regressions")
    }
}

private fun SeriesRecommendation.advice(): String = when (verdict) {
    Verdict.Insufficient -> "Проверьте причины пропусков и повторите запуск."
    Verdict.Unconfirmed -> "Предупреждение: отчёт или проверка неполные. Проверьте изменения перед применением."
    Verdict.Failed ->
        "Предупреждение: нарушения обязательных условий. Проверьте результат перед применением."
    Verdict.Regressions -> "Предупреждение: есть регрессии. Проверьте изменения перед применением."
    Verdict.Decline -> "Есть общий прирост, но часть показателей ухудшилась. Проверьте эти изменения."
    Verdict.AlreadyApplied -> "Настройки этой версии уже применены."
    Verdict.CheckBaseline -> "Проверьте исходное окружение, чтобы подтвердить прирост."
    Verdict.KeepBaseline -> "Оставьте исходные настройки. Прироста качества нет."
    Verdict.Repeat -> "Повторите проверку. Одного исполнения недостаточно для подтверждения результата."
    Verdict.CheckTransfer -> "Проверьте навык на независимом сценарии и контрпримере перед применением."
    Verdict.Review -> "Все повторы прошли проверки. Просмотрите изменения перед применением."
}

private fun ExecutionSnapshot.reasons(column: ExecutionVersion, verdict: Verdict): List<String> {
    val issues = linkedSetOf<String>()
    for (row in column.results) {
        val checks = row.finalOutcomes.associateBy { it.label }
        for (name in verificationLabels.toSet() + checks.keys) {
            val check = checks[name]
            if (check?.passed == true) continue
            issues.add(checkReason(row, name, check))
        }
        if (row.artifacts?.omittedFiles == true || row.artifacts?.compactOmitted == true) {
            issues.add("В отчёт попала только часть изменений. Разделите задачу и повторите запуск.")
        }
        val missing = criteria.indices.filter { row.evidence.getOrNull(it).isNullOrBlank() }
        if (missing.isNotEmpty()) {
            issues.add("Оценщик не обосновал критерии №${missing.joinToString { (it + 1).toString() }}.")
        }
        for ((index, item) in rubric.criteria.withIndex()) {
            val gate = item.gate
            val level = row.levels.getOrNull(index)
            if (level != null && gate != null && level < gate) {
                issues.add("Критерий №${index + 1} · уровень $level, для допуска нужен $gate.")
            }
        }
    }
    if (issues.isEmpty() && verdict == Verdict.Unconfirmed) issues.add(unconfirmedReason(column))
    return issues.toList()
}

@Composable
private fun ConcernScores(snapshot: ExecutionSnapshot, leader: ExecutionVersion, concerns: Collection<String>) {
    for (title in concerns) {
        val index = snapshot.criteria.indexOf(title)
        if (index < 0) continue
        val scores = leader.results.mapNotNull { it.criterionScore(index, snapshot.criteria.size) }
        if (scores.isNotEmpty()) {
            val points = scores.average().levelPoints()
            SkillText("Критерий №${index + 1} набрал $points из 1 · $title", size = 13)
        }
    }
}

private fun checkReason(row: ExecutionResult, name: String, check: VerificationOutcome?): String {
    val status = if (check?.passed == false) "не пройдена" else "нет результата"
    val detail = check?.detail?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(160)
    return when {
        name != VerificationOutcome.Automatic -> "«$name» · $status. ${detail.orEmpty()}".trim()
        check?.passed == false -> "Проверка проекта не прошла. Откройте ошибку на шаге «Исполнение»."
        row.artifacts?.omittedFiles == true || row.artifacts?.compactOmitted == true ->
            "Мастер не смог проверить сборку по неполному списку изменений."
        check == null || row.artifacts?.changedFiles.isNullOrEmpty() ->
            "Нет результата проверки проекта. Откройте сведения об исполнении."
        check.target == null ->
            "Мастер не нашёл команду тестирования для изменённых файлов. " +
                "Проверьте сборку и тесты изменённого модуля вручную."
        detail?.contains("не охватывает") == true ->
            "Проверка ${check.target} охватывает только часть изменённых модулей."
        else -> "Нет результата проверки ${check.target}. Подробности на шаге «Исполнение»."
    }
}

private fun unconfirmedReason(column: ExecutionVersion): String = when {
    column.results.any { it.gate == Gate.Undetermined || it.gate == null } ->
        "Нет решения о допуске. Повторите проверку обязательных условий."
    column.hypothesis?.files.isNullOrEmpty() ->
        "Гипотеза меняет только промпт. В проекте нет настроек для применения."
    else -> "Не удалось сверить настройки с исходными файлами проекта. Повторите запуск."
}
