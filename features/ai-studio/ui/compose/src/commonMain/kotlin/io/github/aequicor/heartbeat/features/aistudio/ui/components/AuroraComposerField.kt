package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

internal fun composerFieldVerticalPadding(touch: Boolean): Dp =
    if (touch) AuroraLayout.ControlGap else AuroraLayout.ControlGap - AuroraLayout.Stroke
