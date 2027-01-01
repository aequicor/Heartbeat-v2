package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import ru.aequicor.uikit.components.selection.AuroraSwitch

/** Controlled immediate setting; an empty label can inherit a name from HbSettingsRow. */
@Composable
fun HbSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AuroraSwitch(label, checked, onCheckedChange, modifier, enabled, targetSize = HbSizes.minimumTarget)
}
