package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout

@Composable
internal actual fun composerGestureMenu(
    currentLink: () -> String?,
    onOpen: (String) -> Unit,
): ComposerGestureMenu {
    var menu by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    return ComposerGestureMenu(
        onLongPress = { url, point -> menu = url to point },
        popup = {
            val active = menu
            if (active != null) {
                val gap = with(LocalDensity.current) { HbAuroraLayout.Space.roundToPx() }
                val position = remember(active, gap) {
                    PromptReferencePopupPosition(Rect(active.second, Size.Zero), gap)
                }
                Popup(position, onDismissRequest = { menu = null }, properties = PopupProperties(focusable = false)) {
                    AuroraChip("Открыть ссылку", {
                        menu = null
                        onOpen(active.first)
                    }, touch = true)
                }
            }
        },
    )
}

// AWT on macOS reports Control + left click as secondary in the buttons mask,
// but still exposes the physical primary button on the original press.
@OptIn(ExperimentalComposeUiApi::class)
internal actual fun PointerEvent.isComposerControlClick(): Boolean =
    button == PointerButton.Primary && keyboardModifiers.isCtrlPressed && buttons.isSecondaryPressed
