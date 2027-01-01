package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.rememberHbMenuPositionProvider
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import kotlinx.coroutines.delay
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val PreviewLines = 5

/** Resolve exactly one token using the same stage, aliases and file scope as the full preview. */
internal fun Experiment.previewVariable(stage: PromptStage, name: String): String {
    val template = prompts.with(stage, "\${$name}")
    return try {
        val message = copy(templates = template).render(stage, preview = true)
        message.substitutions.firstOrNull()?.let { message.body.substring(it.start, it.end) }
            .orEmpty().ifBlank { "Нет значения" }
    } catch (_: IllegalArgumentException) {
        "Значение пока недоступно"
    }
}

@Composable
internal fun rememberVariablePosition(anchor: IntRect): PopupPositionProvider {
    val position = rememberHbMenuPositionProvider()
    return remember(anchor, position) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = position.calculatePosition(anchor, windowSize, layoutDirection, popupContentSize)
        }
    }
}

@Composable
internal fun VariableHover(anchor: IntRect, input: Experiment, stage: PromptStage, name: String) {
    val authoringInk = Tokens.current
    var visible by remember(name, anchor) { mutableStateOf(false) }
    LaunchedEffect(name, anchor) {
        delay(HbMotions.Default.tooltipHoverDelayMs.toLong())
        visible = true
    }
    if (!visible || !LocalWindowInfo.current.isWindowFocused) return
    val value = remember(input, stage, name) { input.previewVariable(stage, name) }
    Popup(
        popupPositionProvider = rememberVariablePosition(anchor),
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
    ) {
        Column(
            Modifier.widthIn(max = Tokens.PromptMenuWidth).padding(Layout.SmallGap)
                .shadow(Tokens.RequestsShadow, SkillUi.shape)
                .background(authoringInk.Canvas, SkillUi.shape)
                .border(Layout.Stroke, authoringInk.InputsBorder, SkillUi.shape)
                .padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
            verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            AuroraText("\${$name}", style = HbTypography.Code.copy(
                fontSize = Tokens.CodeSize, color = authoringInk.VariableInk,
            ))
            AuroraText(value, maxLines = PreviewLines, overflow = TextOverflow.Ellipsis,
                style = HbTypography.Body.copy(
                    fontSize = Tokens.HeaderTitleSize, color = authoringInk.InputsInk,
                    lineHeight = Tokens.BodyLineHeight,
                ))
        }
    }
}
