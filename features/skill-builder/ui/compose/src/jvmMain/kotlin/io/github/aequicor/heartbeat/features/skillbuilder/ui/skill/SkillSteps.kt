package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step

private val Labels = listOf("Параметры", "Гипотезы", "Критерии", "Исполнение", "Сравнение")
private val StepEasing = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)
private const val SlideDuration = 260

@Composable
internal fun HeaderSteps(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { Step.entries.associateWith { FocusRequester() } }
    val available = Step.entries.filter {
        if (state.busy != null) {
            state.seriesRunning && it == Step.Queue || state.canDiscussRunHypotheses && it == Step.Hypotheses
        } else when (it) {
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
                    step, step == state.step, enabled,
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
        StepUnderline(state.step)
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
private fun StepUnderline(step: Step) {
    val motion = HbTheme.motion != HbMotionPreference.Reduced
    val position by animateFloatAsState(
        step.ordinal.toFloat(), animationSpec = tween(if (motion) SlideDuration else 0, easing = StepEasing),
    )
    Spacer(Modifier.fillMaxWidth(1f / Step.entries.size).height(Tokens.HeaderRule)
        .graphicsLayer { translationX = position * size.width }
        .background(Tokens.HeaderInk, CircleShape))
}

@Composable
private fun WizardStep(
    step: Step,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val focus by source.collectIsFocusedAsState()
    val hover by source.collectIsHoveredAsState()
    val color = when {
        selected -> Tokens.HeaderInk
        !enabled -> Tokens.HeaderDisabled
        else -> Tokens.FieldMuted
    }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val label = Labels[step.ordinal]
    BoxWithConstraints(
        modifier.heightIn(min = Tokens.HeaderNavHeight)
            .then(if (hover && enabled) Modifier.background(Tokens.ControlSurface, SkillUi.shape) else Modifier)
            .then(if (focus) Modifier.border(Layout.Stroke, Tokens.HeaderMuted, SkillUi.shape) else Modifier)
            .semantics { contentDescription = label }
            .selectable(selected, source, null, enabled, Role.Tab, onClick),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxWidth < Tokens.HeaderStageWidth * scale
        val title: @Composable () -> Unit = {
            BasicText(label, style = HbTypography.Label.copy(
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
                StepNumber(step, selected)
                title()
            }
        } else {
            Row(
                Modifier.padding(bottom = Tokens.HeaderRule),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepNumber(step, selected)
                title()
            }
        }
    }
}

@Composable
private fun StepNumber(step: Step, selected: Boolean) {
    Box(
        Modifier.size(Tokens.StepIndicator * LocalDensity.current.fontScale.coerceAtLeast(1f))
            .background(if (selected) Tokens.HeaderInk else Tokens.Canvas, CircleShape)
            .border(Layout.Stroke, if (selected) Tokens.HeaderInk else Tokens.HeaderEdge, CircleShape),
        Alignment.Center,
    ) {
        BasicText((step.ordinal + 1).toString(), style = HbTypography.Label.copy(
            color = if (selected) Tokens.OnAction else Tokens.FieldMuted, fontSize = Tokens.DetailSize,
        ))
    }
}
