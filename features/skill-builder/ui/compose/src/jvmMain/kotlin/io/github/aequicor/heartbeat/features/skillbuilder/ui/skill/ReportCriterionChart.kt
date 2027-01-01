package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val PreviewRows = 6
private const val LevelLabelWidth = 110

/** The denominator is the number of levels, not the normalized quality score. */
@Composable
internal fun ReportCriterionChart(snapshot: ExecutionSnapshot, result: ExecutionResult) {
    val criteria = snapshot.rubric.criteria
    if (result.levels.size != criteria.size || result.levels.none { it != null }) return
    val column = snapshot.versionOf(result)
    val prior = column?.let(snapshot::previousVersion)
    val previous = if (column?.number == null) {
        snapshot.results.singleOrNull {
            it.environment == result.environment && it.number == result.number - 1 && it.restored
        }
    } else {
        prior?.results?.lastOrNull { it.restored }
    }
    val order = remember(result.id, previous?.id, criteria) {
        criterionOrder(criteria, result, previous)
    }
    var expanded by remember(result.id) { mutableStateOf(false) }
    val label = when {
        previous == null -> "Уровни по критериям"
        prior != null -> "Уровни по критериям · версия ${prior.number} → ${column.number}"
        else -> "Уровни по критериям · повтор ${previous.number} → ${result.number}"
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
    ) {
        SkillText(label, bold = true, size = 13)
        val shown = if (expanded) order else order.take(PreviewRows)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < Tokens.CriterionCompactWidth * LocalDensity.current.fontScale
            Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                for (index in shown) {
                    CriterionLevelRow(
                        criteria[index], result.levels[index], previous?.levels?.getOrNull(index), compact,
                    )
                }
            }
        }
        if (order.size > PreviewRows) {
            DisableSelection {
                val action = if (expanded) "Свернуть критерии" else "Все критерии · ${order.size}"
                RuleDisclosure(action, expanded) { expanded = !expanded }
            }
        }
        SkillComparisonDivider()
    }
}

private fun criterionOrder(
    criteria: List<Criterion>,
    result: ExecutionResult,
    previous: ExecutionResult?,
): List<Int> = criteria.indices.sortedBy { index ->
    val current = result.levels[index]
    when {
        belowGate(current, criteria[index]) -> 0
        previous != null && current != previous.levels.getOrNull(index) -> 1
        else -> 2
    }
}

private fun belowGate(level: Int?, criterion: Criterion): Boolean {
    val gate = criterion.gate ?: return false
    return level != null && level < gate
}

@Composable
private fun CriterionLevelRow(criterion: Criterion, level: Int?, previous: Int?, compact: Boolean) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val failed = belowGate(level, criterion)
    val color = when {
        failed -> workspaceInk.Error
        previous != null && level != null && level < previous -> authoringInk.HeaderAssessment
        else -> authoringInk.HeaderExecution
    }
    val label = if (failed) "${criterion.title} · порог ${criterion.gate}" else criterion.title
    val maximum = criterion.levels.size
    val current = "${level ?: "—"}/$maximum"
    val mark = if (previous != null) "$previous → $current" else current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        if (compact) SkillText(label, size = 13)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        ) {
            if (!compact) SkillText(label, Modifier.weight(1f), size = 13)
            Row(
                Modifier.weight(1f).height(Tokens.CriterionWeightBar).clip(SkillUi.shape),
                horizontalArrangement = Arrangement.spacedBy(Tokens.CriterionWeightGap),
            ) {
                for (step in 1..maximum) {
                    val ink = if (level != null && step <= level) color else authoringInk.SelectionSurface
                    Box(Modifier.weight(1f).fillMaxHeight().background(ink))
                }
            }
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            Box(Modifier.width(LevelLabelWidth.dp * scale), contentAlignment = Alignment.CenterEnd) {
                SkillText(mark, size = 13, bold = true, color = color)
            }
        }
    }
}
