package io.github.aequicor.heartbeat.features.aistudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

@Composable
internal fun htmlWidgetThemeTokens(): Map<String, String> {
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
