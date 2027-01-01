package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Phase
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private enum class Marker { Done, Current, Pending, Paused, Warning, Failed, Skipped }

@Composable
internal fun QueuePhases(state: SkillState, row: ExecutionResult?, active: Boolean, paused: Boolean) {
    val phase = state.phase.takeIf { active }
    val failure = row?.displayFailure?.takeUnless { active }
    val complete = row?.restored == true && !paused
    val recovered = row?.workspaceRestored == true && !active && !paused
    val executed = complete || paused || phase == Phase.Evaluate || phase == Phase.Restore ||
        failure?.stage == ExecutionResult.Failure.Stage.Evaluate
    val prepared = executed || phase == Phase.Execute
    val skipped = row?.review != null && complete
    val manual = reviewMarker(state, row, paused, executed)
    val evaluation = assessmentMarker(row, phase, failure, complete, skipped)
    Column(Modifier.fillMaxWidth().padding(horizontal = Layout.Glyph, vertical = Layout.Space)) {
        PhaseLine("Подготовка", marker(prepared, phase == Phase.Prepare,
            failure?.stage == ExecutionResult.Failure.Stage.Prepare), first = true)
        PhaseLine("Исполнение", marker(executed, phase == Phase.Execute,
            failure?.stage == ExecutionResult.Failure.Stage.Execute))
        PhaseLine("Ручная проверка", manual)
        PhaseLine(if (skipped) "Без оценки" else "Оценка", evaluation)
        PhaseLine("Восстановление", marker(recovered, phase == Phase.Restore,
            failure?.stage == ExecutionResult.Failure.Stage.Restore), last = true)
    }
}

private fun reviewMarker(state: SkillState, row: ExecutionResult?, paused: Boolean, executed: Boolean): Marker {
    val reviewed = row != null && state.run?.inputs?.hasBreakpoint(row.environment, row.number) == true
    return when {
        paused -> Marker.Paused
        !executed -> Marker.Pending
        row?.review != null || reviewed -> Marker.Done
        else -> Marker.Skipped
    }
}

private fun assessmentMarker(
    row: ExecutionResult?,
    phase: Phase?,
    failure: ExecutionResult.Failure?,
    complete: Boolean,
    skipped: Boolean,
): Marker = when {
    failure?.stage == ExecutionResult.Failure.Stage.Evaluate -> Marker.Failed
    phase == Phase.Evaluate -> Marker.Current
    skipped -> Marker.Skipped
    complete && row?.assessmentGap() != null -> Marker.Warning
    complete || phase == Phase.Restore -> Marker.Done
    else -> Marker.Pending
}

private fun marker(done: Boolean, current: Boolean, failed: Boolean): Marker = when {
    failed -> Marker.Failed
    current -> Marker.Current
    done -> Marker.Done
    else -> Marker.Pending
}

@Composable
private fun PhaseLine(
    label: String,
    marker: Marker,
    first: Boolean = false,
    last: Boolean = false,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val highlighted = marker == Marker.Current || marker == Marker.Paused
    val color = when (marker) {
        Marker.Pending, Marker.Skipped -> authoringInk.QueueSecondary
        Marker.Failed -> workspaceInk.Error
        Marker.Warning -> workspaceInk.Warning
        else -> authoringInk.QueueText
    }
    Box {
        Canvas(Modifier.matchParentSize()) {
            val x = Tokens.QueueNode.toPx() / 2f
            val y = Tokens.QueuePhaseHeight.toPx() / 2f
            val gap = Tokens.QueueConnectorGap.toPx()
            if (!first) drawLine(authoringInk.QueueEdge, Offset(x, 0f), Offset(x, y - gap), Layout.Stroke.toPx())
            if (!last) drawLine(authoringInk.QueueEdge, Offset(x, y + gap), Offset(x, size.height),
                Layout.Stroke.toPx())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.QueuePhaseTextGap)) {
            Box(Modifier.heightIn(min = Tokens.QueuePhaseHeight), contentAlignment = Alignment.Center) {
                PhaseNode(marker, color)
            }
            Box(Modifier.heightIn(min = Tokens.QueuePhaseHeight), contentAlignment = Alignment.CenterStart) {
                SkillText(label, bold = highlighted, color = color, size = 13)
            }
        }
    }
}

@Composable
private fun PhaseNode(marker: Marker, color: Color) {
    val authoringInk = Tokens.current
    val live = marker == Marker.Current || marker == Marker.Paused
    val fill = if (live) authoringInk.QueueText else Color.Transparent
    Box(Modifier.size(Tokens.QueueNode).background(fill, CircleShape), Alignment.Center) {
        when (marker) {
            Marker.Done -> HbIcon(HbIconGlyph.Check, tint = color, size = Tokens.QueueClockSize)
            Marker.Paused -> QueuePause(authoringInk.OnAction, Tokens.QueueMarker)
            Marker.Warning, Marker.Failed -> HbIcon(HbIconGlyph.ShieldAlert, tint = color, size = Layout.Glyph)
            Marker.Skipped -> HbIcon(
                HbIconGlyph.ChevronDown, Modifier.rotate(Tokens.QueueChevronClosed), tint = color, size = Layout.Glyph,
            )
            Marker.Current -> QueuePlay()
            Marker.Pending -> Canvas(Modifier.size(Layout.ActiveMarker)) {
                val stroke = Layout.Stroke.toPx()
                drawCircle(color, radius = (size.minDimension - stroke) / 2f, style = Stroke(stroke))
            }
        }
    }
}
