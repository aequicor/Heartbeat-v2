package io.github.aequicor.heartbeat.shell.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.WorkspaceRegistration
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

/** Phone navigation uses the width of the screen. Keep one mounted editor when rotating. */
@Composable
internal fun WorkspaceLayout(
    workspaces: List<WorkspaceRegistration>,
    activeFeature: String,
    showPanelShadow: Boolean,
    onOpen: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val bottom = maxWidth < Layout.HeaderMetricsCompactAt && HbSizes.minimumTarget >= Layout.TouchTarget
        var height by remember { mutableIntStateOf(0) }
        val covered = with(LocalDensity.current) { if (bottom) height.toDp() else Dp.Hairline }
        Column(Modifier.fillMaxSize()) {
            // The keyboard covers the bar. Let the page apply only the remaining IME inset.
            Row(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(PaddingValues(bottom = covered))) {
                if (!bottom) WorkspaceRail(workspaces, activeFeature, showPanelShadow, onOpen)
                Column(Modifier.weight(1f)) { content() }
            }
            if (bottom) {
                WorkspaceBottomBar(
                    workspaces, activeFeature, onOpen, Modifier.onSizeChanged { height = it.height },
                )
            }
        }
    }
}
