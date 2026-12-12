package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

@Composable
@ReadOnlyComposable
internal fun auroraMessageStyle(): TextStyle = HbTypography.Body.copy(color = AuroraColors.MessageInk)

internal data class AuroraHeadingSize(val fontSize: Float, val lineHeight: Float)

private data class HeadingMetric(val size: Int, val line: Int)

private val HeadingMetrics = listOf(
    HeadingMetric(24, 32), HeadingMetric(20, 28), HeadingMetric(18, 26),
    HeadingMetric(17, 24), HeadingMetric(16, 22), HeadingMetric(14, 20),
)
private const val TouchBodyFontSize = 16f
private const val DesktopBodyFontSize = 15f

/**
 * Scaled heading font size and line height (in sp) shared by the message renderer and the live
 * editor, so a heading looks identical in a reply and in the composer.
 */
internal fun auroraHeadingSize(level: Int, bodyFontSize: Float, touch: Boolean): AuroraHeadingSize {
    val metric = HeadingMetrics[(level - 1).coerceIn(0, HeadingMetrics.lastIndex)]
    val factor = bodyFontSize / if (touch) TouchBodyFontSize else DesktopBodyFontSize
    return AuroraHeadingSize(metric.size * factor, metric.line * factor)
}

@Composable
@ReadOnlyComposable
internal fun auroraLabelStyle(color: Color): TextStyle = HbTypography.Label.copy(color = color)

@Composable
@ReadOnlyComposable
internal fun auroraTimestampStyle(): TextStyle = HbTypography.Metadata.copy(color = AuroraColors.MessageMuted)

internal enum class AuroraWorkRole {
    Action, StageTitle, Summary, Detail, Metadata,
}

@Composable
internal fun AuroraWorkText(
    text: String,
    role: AuroraWorkRole,
    modifier: Modifier = Modifier,
    color: Color = AuroraColors.WorkInk,
    maxLines: Int = Int.MAX_VALUE,
    revealKey: Any? = null,
    animateReveal: Boolean = true,
    cascadeReplacement: Boolean = false,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val style = when (role) {
        AuroraWorkRole.Action -> HbTypography.Label
        AuroraWorkRole.StageTitle -> HbTypography.PaneTitle
        AuroraWorkRole.Summary -> HbTypography.Caption
        AuroraWorkRole.Metadata -> HbTypography.Metadata
        AuroraWorkRole.Detail -> HbTypography.Detail
    }
    val ink = style.copy(color = color)
    if (replyTextRevealProvided() || cascadeReplacement) {
        AuroraReplyText(
            text, modifier, ink, onTextLayout = onTextLayout ?: {}, revealKey = revealKey ?: remember { Any() },
            maxLines = maxLines, overflow = TextOverflow.Ellipsis, cascade = false, animateReveal = animateReveal,
            cascadeReplacement = cascadeReplacement,
        )
    } else {
        BasicText(text, modifier, ink, onTextLayout = onTextLayout, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}
