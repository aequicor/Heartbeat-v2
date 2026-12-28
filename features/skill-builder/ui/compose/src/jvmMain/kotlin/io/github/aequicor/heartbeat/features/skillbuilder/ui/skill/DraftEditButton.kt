package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.DraftChat

@Composable
internal fun DraftEditButton(hasDraft: Boolean, hasProposal: Boolean, chat: DraftChat?, onEdit: () -> Unit) {
    val status = when {
        !chat?.requests.isNullOrEmpty() -> "Агент ждёт ответа"
        chat?.running == true -> "Агент работает"
        hasProposal -> "Есть предложение агента"
        hasDraft -> "Есть черновик"
        else -> "Доработать гипотезу"
    }
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    HbTooltip(status) {
        Box(
            Modifier.size(Tokens.IconTarget).skillFocus()
                .background(if (hover || focus) Tokens.SelectionSurface else Tokens.Canvas, SkillUi.shape)
                .semantics {
                    contentDescription = "Доработать гипотезу"
                    stateDescription = status
                }
                .clickable(source, null, role = Role.Button, onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) {
            if (chat?.running == true) WorkingRobot()
            else WorkingRobot(active = false, ink = Tokens.Ink)
            if (hasDraft || hasProposal) {
                val tint = if (chat?.requests.isNullOrEmpty() && !hasProposal) Tokens.HeaderGeneration
                else Tokens.HeaderAssessment
                Box(Modifier.align(Alignment.TopEnd).size(Layout.Space).background(tint, CircleShape))
            }
        }
    }
}

@Composable
internal fun WorkingRobot(active: Boolean = true, ink: Color = Tokens.HeaderGeneration) {
    val signal = if (!active || HbTheme.motion == HbMotionPreference.Reduced) 1f else {
        rememberInfiniteTransition(label = "Агент работает").animateFloat(
            initialValue = 0.35f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "Индикатор антенны",
        ).value
    }
    Canvas(Modifier.size(Layout.Glyph)) {
        val u = size.minDimension / 24f
        val line = 1.8f * u
        val centerX = size.minDimension / 2
        val bodyTop = 8 * u
        val eyeTop = 13 * u
        val antennaY = 3 * u
        val corner = 4 * u
        val bodyWidth = 18 * u
        val bodyHeight = 13 * u
        val eyeBottom = 16 * u
        val signalRadius = 2.4f * u
        drawLine(ink, Offset(centerX, corner), Offset(centerX, bodyTop), line)
        drawCircle(ink, signalRadius, Offset(centerX, antennaY), alpha = signal)
        drawRoundRect(
            ink, Offset(centerX - bodyWidth / 2, bodyTop), Size(bodyWidth, bodyHeight),
            CornerRadius(corner), style = Stroke(line),
        )
        val eyeInset = 3 * u
        for (x in listOf(centerX - eyeInset, centerX + eyeInset)) {
            drawLine(ink, Offset(x, eyeTop), Offset(x, eyeBottom), line, StrokeCap.Round)
        }
    }
}
