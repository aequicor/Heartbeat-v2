package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.resources.Res
import io.github.aequicor.heartbeat.designsystem.resources.hb_busy
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.components.AuroraButton
import ru.aequicor.uikit.components.AuroraButtonStyle

/** Translate action roles and the localized announcement at the application boundary. */
@Composable
fun HbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    busyLabel: String? = null,
    variant: HbButtonVariant = HbButtonVariant.Primary,
) {
    AuroraButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        style = when (variant) {
            HbButtonVariant.Primary, HbButtonVariant.Destructive -> AuroraButtonStyle.Primary
            HbButtonVariant.Secondary -> AuroraButtonStyle.Secondary
            HbButtonVariant.Ghost -> AuroraButtonStyle.Ghost
        },
        busy = busy,
        busyLabel = busyLabel ?: stringResource(Res.string.hb_busy),
        destructive = variant == HbButtonVariant.Destructive,
        minHeight = HbSizes.controlHeight,
        shape = HbShapes.Small,
    )
}
