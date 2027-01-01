package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitInitial
import ru.aequicor.uikit.workspace.WorkspaceSize

/**
 * Desktop entry point. The launch is the typed [UiKitInitial.launch]; automation can override it
 * with `-Phb.uikit.*` or `HB_UIKIT_*` without editing this file.
 */
object UiKitSandboxEntry {

    @JvmStatic
    fun main(args: Array<String>) {
        application {
            Window(
                onCloseRequest = ::exitApplication,
                title = "Heartbeat Lab — Aurora UI kit",
                state = rememberWindowState(
                    size = DpSize(UiKitInitial.launch.width.dp, WorkspaceSize.InspectorHeight),
                ),
            ) {
                UiKitSandboxApp(initial = UiKitInitial.launch)
            }
        }
    }
}
