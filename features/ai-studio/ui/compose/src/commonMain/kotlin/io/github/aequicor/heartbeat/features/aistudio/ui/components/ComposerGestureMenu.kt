package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.platform.UriHandler

/** Android adds an action to the native selection toolbar. Desktop touch has no such toolbar. */
internal class ComposerGestureMenu(
    val modifier: Modifier = Modifier,
    val onLongPress: (String, Offset) -> Unit = { _, _ -> },
    val popup: @Composable () -> Unit = {},
)

@Composable
internal expect fun composerGestureMenu(
    currentLink: () -> String?,
    onOpen: (String) -> Unit,
): ComposerGestureMenu

internal expect fun PointerEvent.isComposerControlClick(): Boolean

internal fun UriHandler.openComposerLink(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) {
        // The platform does not have an application that can handle this URL.
    }
}
