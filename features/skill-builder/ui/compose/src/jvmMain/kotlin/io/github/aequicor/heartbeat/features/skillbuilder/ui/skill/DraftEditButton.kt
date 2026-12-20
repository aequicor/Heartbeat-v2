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
    val focus by source.collectIsFocusedAsState()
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
            else HbIcon(HbIconGlyph.Pencil, tint = Tokens.Ink, size = Layout.PaneGap)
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
        drawLine(ink, Offset(12 * u, 4 * u), Offset(12 * u, 8 * u), line)
        drawCircle(ink, 2.4f * u, Offset(12 * u, 3 * u), alpha = signal)
        drawRoundRect(ink, Offset(3 * u, 8 * u), Size(18 * u, 13 * u), CornerRadius(4 * u), style = Stroke(line))
        for (x in listOf(9f, 15f)) {
            drawLine(ink, Offset(x * u, 13 * u), Offset(x * u, 16 * u), line, StrokeCap.Round)
        }
    }
}
