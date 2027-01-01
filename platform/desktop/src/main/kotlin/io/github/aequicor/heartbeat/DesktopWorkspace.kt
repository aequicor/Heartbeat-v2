package io.github.aequicor.heartbeat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.di.DesktopGraph
import io.github.aequicor.heartbeat.features.mcp.ui.McpToolConfirmationHost
import io.github.aequicor.heartbeat.shell.ShellComponent
import io.github.aequicor.heartbeat.shell.ui.ShellScreen

/** All clients of the frame, including the caption background, resolve the same theme. */
@Composable
internal fun DesktopWorkspace(
    graph: DesktopGraph,
    shell: ShellComponent,
    appearance: HbAppearance,
    codeFont: FontFamily,
    modifier: Modifier = Modifier,
) {
    val renderers = remember(graph) { graph.renderers }
    HbTheme(appearance = appearance, fontFamily = HbAuroraFont(), codeFontFamily = codeFont) {
        HbDesktopFocusIndication(modifier.fillMaxSize().background(HbTheme.colors.surface.canvas)) {
            ShellScreen(component = shell, renderers = renderers, modifier = Modifier.fillMaxSize())
            McpToolConfirmationHost(graph.mcpToolConfirmations)
        }
    }
}
