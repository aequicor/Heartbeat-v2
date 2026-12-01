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
    val clipboard = remember(selection, delegate) { RichSelectionClipboard(delegate, selection) }
    CompositionLocalProvider(LocalClipboard provides clipboard) { content() }
}

@OptIn(ExperimentalComposeUiApi::class)
private class RichSelectionClipboard(
    private val delegate: Clipboard,
    private val selection: SelectionState,
) : Clipboard by delegate {

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val parts = selection.selectedTexts.filterNot(AnnotatedString::isEmpty)
        if (parts.isEmpty()) {
            delegate.setClipEntry(clipEntry)
            return
        }
        delegate.setClipEntry(
            ClipEntry(
                ClipboardTransferable(
                    plain = parts.joinToString("\n") { it.text },
                    markdown = null,
                    html = parts.toClipboardHtml(),
                ),
            ),
        )
    }
}
