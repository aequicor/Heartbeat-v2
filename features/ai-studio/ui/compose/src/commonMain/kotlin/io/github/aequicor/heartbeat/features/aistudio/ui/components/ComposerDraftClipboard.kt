package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.text.TextRange

/** Always copy the selected source interval, including markers hidden by the frozen preview. */
@OptIn(ExperimentalComposeUiApi::class)
internal class ComposerDraftClipboard(
    private val delegate: Clipboard,
    private val state: TextFieldState,
    private val beforePaste: () -> Unit,
) : Clipboard by delegate {

    private var collapsedSelection: Selection? = null

    override suspend fun getClipEntry(): ClipEntry? {
        val entry = delegate.getClipEntry()?.also { beforePaste() }
        val markdown = entry?.draftMarkdown() ?: return entry
        val selection = state.selection
        val value = androidx.compose.ui.text.input.TextFieldValue(state.text.toString(), selection)
        val pasted = value.insertClipboardMarkdown(markdown)
        val end = pasted.text.length - (value.text.length - selection.max)
        return draftClipEntry(pasted.text.substring(selection.min, end))
    }

    fun beforeSelectionChanges(source: CharSequence, previous: TextRange, next: TextRange) {
        collapsedSelection = if (next.collapsed && !previous.collapsed) {
            Selection(source, previous)
        } else null
    }

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val selection = state.selection
        val source = when {
            !selection.collapsed -> Selection(state.text, selection)
            else -> collapsedSelection
        }
        collapsedSelection = null
        delegate.setClipEntry(
            if (clipEntry == null || source == null) clipEntry else {
                draftClipEntry(source.text.subSequence(source.range.min, source.range.max).toString())
            },
        )
    }

    private data class Selection(val text: CharSequence, val range: TextRange)
}

@OptIn(ExperimentalComposeUiApi::class)
internal expect fun draftClipEntry(text: String): ClipEntry

@OptIn(ExperimentalComposeUiApi::class)
internal expect fun ClipEntry.draftMarkdown(): String?
