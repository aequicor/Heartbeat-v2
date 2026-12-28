package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent

@Composable
internal actual fun composerGestureMenu(
    currentLink: () -> String?,
    onOpen: (String) -> Unit,
): ComposerGestureMenu = ComposerGestureMenu(
    modifier = Modifier.appendTextContextMenuComponents {
        val url = currentLink() ?: return@appendTextContextMenuComponents
        separator()
        item(key = "composer-open-link", label = "Открыть ссылку") {
            close()
            onOpen(url)
        }
    },
)

internal actual fun PointerEvent.isComposerControlClick(): Boolean = false
