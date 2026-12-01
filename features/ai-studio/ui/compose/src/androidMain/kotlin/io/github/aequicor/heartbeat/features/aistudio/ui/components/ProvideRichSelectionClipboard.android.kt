package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable

@Composable
internal actual fun ProvideRichSelectionClipboard(
    selection: SelectionState,
    content: @Composable () -> Unit,
) {
    content()
}
