package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.components.AuroraTooltip
import ru.aequicor.uikit.workspace.WorkspaceSize

/** The host supplies localized content. The kit owns delay, hit testing and popup placement. */
@Composable
fun HbTooltip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    AuroraTooltip(text, enabled, modifier, label = LocalHbTooltipLabel.current, content = content)
}

/** The surrounding surface can style its hints while HbTooltip owns positioning and interaction. */
@Suppress("CompositionLocalAllowlist")
val LocalHbTooltipLabel = staticCompositionLocalOf<@Composable (String) -> Unit> { { DefaultTooltipLabel(it) } }

@Composable
private fun DefaultTooltipLabel(text: String) {
    val colors = HbTheme.colors
    val shape = HbShapes.Small
    AuroraText(
        text = text,
        modifier = Modifier.clip(shape).background(colors.surface.raised)
            .border(TOOLTIP_BORDER, colors.border.subtle, shape)
            .padding(horizontal = HbSpacing.S, vertical = HbSpacing.Xs),
        style = HbTypography.Caption,
        color = { colors.text.primary },
    )
}

private val TOOLTIP_BORDER = WorkspaceSize.Stroke
