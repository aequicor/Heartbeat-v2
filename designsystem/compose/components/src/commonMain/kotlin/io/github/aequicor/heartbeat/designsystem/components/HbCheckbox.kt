package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import ru.aequicor.uikit.components.selection.AuroraCheckbox

/** Preserves the Heartbeat density and public checkbox contract (HB-DS-018). */
@Composable
fun HbCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false,
    enabled: Boolean = true,
) {
    AuroraCheckbox(
        label = label,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        indeterminate = indeterminate,
        enabled = enabled,
        targetSize = HbSizes.minimumTarget,
    )
}
