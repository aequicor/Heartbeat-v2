package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private val Labels = listOf("Параметры", "Гипотезы", "Критерии", "Исполнение", "Сравнение")

@Composable
internal fun HeaderSteps(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { Step.entries.associateWith { FocusRequester() } }
    val available = Step.entries.filter {
        when (it) {
            Step.Inputs -> true
            Step.Comparison -> state.run != null
            else -> input.prompt.isNotBlank()
        }
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            Step.entries.forEach { step ->
                val enabled = step in available
                WizardStep(
                    step, step == state.step, enabled, state.signalFor(step),
                    onClick = { onAction(SkillAction.Navigate(step)) },
                    modifier = Modifier.weight(1f).focusRequester(focus.getValue(step)).onPreviewKeyEvent {
                        if (!enabled || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val next = adjacent(step, it.key, available) ?: return@onPreviewKeyEvent false
                        focus.getValue(next).requestFocus()
                        onAction(SkillAction.Navigate(next))
                        true
                    },
                )
            }
        }
    }
}

private fun adjacent(step: Step, key: Key, available: List<Step>): Step? {
    val index = available.indexOf(step)
    return when (key) {
        Key.DirectionLeft -> available.getOrNull(index - 1) ?: available.last()
        Key.DirectionRight -> available.getOrNull(index + 1) ?: available.first()
        Key.MoveHome -> available.first()
        Key.MoveEnd -> available.last()
        else -> null
    }
}

@Composable
private fun WizardStep(
    step: Step,
    selected: Boolean,
    enabled: Boolean,
    signal: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focus = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    val hover by source.collectIsHoveredAsState()
    val color = when {
        signal != null -> authoringInk.HeaderGeneration
        selected -> authoringInk.HeaderInk
        !enabled -> authoringInk.HeaderDisabled
        else -> authoringInk.FieldMuted
    }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val label = Labels[step.ordinal]
    BoxWithConstraints(
        modifier.heightIn(min = Tokens.HeaderNavHeight)
            .then(if (hover && enabled) Modifier.background(authoringInk.ControlSurface, SkillUi.shape) else Modifier)
            .then(if (focus) Modifier.border(Layout.Stroke, authoringInk.HeaderMuted, SkillUi.shape) else Modifier)
            .semantics { contentDescription = label; signal?.let { stateDescription = it } }
            .selectable(selected, source, null, enabled, Role.Tab, onClick),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxWidth < Tokens.HeaderStageWidth * scale
        val title: @Composable () -> Unit = {
            AuroraText(label, style = HbTypography.Label.copy(
                textAlign = TextAlign.Center,
                color = color, fontSize = if (compact) Tokens.DetailSize else Tokens.HeaderStepSize,
                lineHeight = Tokens.CodeLineHeight,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ))
        }
        if (compact) {
            Column(
                Modifier.padding(top = Layout.ControlGap, bottom = Layout.Space),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
            ) {
                StepNumber(step, selected, signal)
                title()
            }
        } else {
            Row(
                Modifier.padding(bottom = Tokens.HeaderRule),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepNumber(step, selected, signal)
                title()
            }
        }
    }
}

@Composable
private fun StepNumber(step: Step, selected: Boolean, signal: String?) {
    val authoringInk = Tokens.current
    Box(
        Modifier.size(Tokens.StepIndicator * LocalDensity.current.fontScale.coerceAtLeast(1f))
            .background(if (selected) authoringInk.HeaderInk else authoringInk.Canvas, CircleShape)
            .border(Layout.Stroke, if (selected) authoringInk.HeaderInk else authoringInk.HeaderEdge, CircleShape),
        Alignment.Center,
    ) {
        val mark = when (signal) {
            "Ошибка" -> "!"
            "Требуется ответ" -> "?"
            "Агент работает" -> "…"
            else -> (step.ordinal + 1).toString()
        }
        AuroraText(mark, style = HbTypography.Label.copy(
            color = if (selected) authoringInk.OnAction else authoringInk.FieldMuted, fontSize = Tokens.DetailSize,
        ))
    }
}

private fun SkillState.signalFor(step: Step): String? {
    val target = when (runningStage) {
        SkillState.Stage.Generation -> Step.Hypotheses
        SkillState.Stage.Criteria -> Step.Criteria
        SkillState.Stage.Execution, SkillState.Stage.Assessment, SkillState.Stage.Preparation -> Step.Queue
        else -> this.step
    }
    return when {
        step != target -> null
        failure != null -> "Ошибка"
        requests.isNotEmpty() -> "Требуется ответ"
        busy != null -> "Агент работает"
        else -> null
    }
}
