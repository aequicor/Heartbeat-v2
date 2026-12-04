package io.github.aequicor.heartbeat.features.aistudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.ui.components.auroraMessageColumnWidth

@Composable
internal fun BindHtmlWidgetDisplay(width: Dp, readingWidth: Dp, touch: Boolean, onAction: (AiStudioAction) -> Unit) {
    val tokens = htmlWidgetThemeTokens()
    val density = LocalDensity.current
    val widthCssPx = width.takeIf { it.value.isFinite() }?.let {
        with(density) {
            val extraWidth = if (touch) Dp.Hairline else (readingWidth - AuroraLayout.Header).coerceAtLeast(Dp.Hairline)
            val column = auroraMessageColumnWidth(
                width.roundToPx(), readingWidth, AuroraLayout.Transcript + extraWidth, touch,
            )
            val bubble = minOf(column, (AuroraLayout.AgentBubble + extraWidth).roundToPx())
            val inset = if (touch) AuroraLayout.ContentInset else AuroraLayout.MessageAttachmentInset
            (bubble - inset.roundToPx() * 2).toDp().value.toInt().takeIf { it > 0 }
        }
    }
    LaunchedEffect(tokens, widthCssPx) { onAction(AiStudioAction.UpdateHtmlWidgetTheme(tokens, widthCssPx)) }
}

@Composable
private fun htmlWidgetThemeTokens(): Map<String, String> {
    val colors = HbTheme.colors
    val density = LocalDensity.current
    val body = HbTypography.Body
    val title = HbTypography.Title
    fun cssPixels(size: TextUnit) = with(density) { "${size.toPx() / density.density}px" }
    return mapOf(
        "canvas" to colors.surface.canvas.cssHex(),
        "surface" to colors.surface.base.cssHex(),
        "surface-subtle" to colors.surface.subtle.cssHex(),
        "text" to colors.text.primary.cssHex(),
        "text-secondary" to colors.text.secondary.cssHex(),
        "border" to colors.border.subtle.cssHex(),
        "accent" to colors.accent.foreground.cssHex(),
        "action" to colors.action.primaryBackground.cssHex(),
        "on-action" to colors.action.primaryForeground.cssHex(),
        "selection" to colors.selection.background.cssHex(),
        "on-selection" to colors.selection.foreground.cssHex(),
        "focus" to colors.focus.cssHex(),
        "font-family" to "system-ui, sans-serif",
        "body-size" to cssPixels(body.fontSize),
        "body-line-height" to cssPixels(body.lineHeight),
        "title-size" to cssPixels(title.fontSize),
        "title-line-height" to cssPixels(title.lineHeight),
    )
}

private fun Color.cssHex(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()
