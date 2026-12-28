package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.AnnotatedString

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun ProvideRichSelectionClipboard(
    selection: SelectionState,
    content: @Composable () -> Unit,
) {
    val delegate = LocalClipboard.current
    val row = LocalAuroraReferenceRow.current
    val clipboard = remember(selection, delegate, row) { RichSelectionClipboard(delegate, selection, row) }
    CompositionLocalProvider(LocalClipboard provides clipboard) { content() }
}

@OptIn(ExperimentalComposeUiApi::class)
private class RichSelectionClipboard(
    private val delegate: Clipboard,
    private val selection: SelectionState,
    private val row: AuroraReferenceRow?,
) : Clipboard by delegate {

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val parts = selection.selectedTexts.filterNot(AnnotatedString::isEmpty).listClipboardParts()
        if (parts.isEmpty()) {
            delegate.setClipEntry(clipEntry)
            return
        }
        val markdown = row?.clipboardMarkdown(selection)
        delegate.setClipEntry(
            ClipEntry(
                ClipboardTransferable(
                    plain = parts.joinToString("\n") { it.text },
                    markdown = markdown,
                    html = parts.toClipboardHtml(),
                ),
            ),
        )
    }
}
