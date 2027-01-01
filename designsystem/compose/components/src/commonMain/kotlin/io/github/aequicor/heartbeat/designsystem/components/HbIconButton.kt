package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import ru.aequicor.uikit.components.AuroraIconButton

@Composable
fun HbIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    AuroraIconButton(contentDescription, onClick, modifier, enabled, HbSizes.minimumTarget, content)
}
