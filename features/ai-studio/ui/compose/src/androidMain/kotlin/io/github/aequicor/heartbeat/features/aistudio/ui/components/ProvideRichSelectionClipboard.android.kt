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
    val clipboard = remember(selection, delegate, row) {
        object : Clipboard by delegate {
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val parts = selection.selectedTexts.filterNot(AnnotatedString::isEmpty)
                val rows = parts.listClipboardParts()
                val markdown = row?.clipboardMarkdown(selection)
                val entry = if (clipEntry != null && (rows != parts || markdown != null)) {
                    val plain = draftClipEntry(rows.joinToString("\n") { it.text })
                    ClipEntry(plain.clipData.withDraftMarkdown(markdown))
                } else clipEntry
                delegate.setClipEntry(entry)
            }
        }
    }
    CompositionLocalProvider(LocalClipboard provides clipboard, content = content)
}
