package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable

@Composable
internal expect fun ProvideRichSelectionClipboard(
    selection: SelectionState,
    content: @Composable () -> Unit,
)

internal fun AuroraReferenceRow.clipboardMarkdown(selection: SelectionState): String? {
    val region = regions.firstOrNull { it.selection === selection } ?: return null
    val range = selected(region)?.range
    return range?.let { markdownFragment(region.rawText, it.start until it.endExclusive) }
}
