package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.text.TextRange

/** Compose copies the visual selection. Restore its source when some of it is outside the layout. */
@OptIn(ExperimentalComposeUiApi::class)
internal class ComposerDraftClipboard(
    private val delegate: Clipboard,
    private val state: TextFieldState,
    private val window: () -> TextRange,
) : Clipboard by delegate {

    private var collapsedSelection: Selection? = null

    fun beforeSelectionChanges(source: CharSequence, previous: TextRange, next: TextRange) {
        collapsedSelection = if (next.collapsed && previous.crossesWindow(window())) {
            Selection(source, previous)
        } else null
    }

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val selection = state.selection
        val source = when {
            selection.crossesWindow(window()) -> Selection(state.text, selection)
            selection.collapsed -> collapsedSelection
            else -> null
        }
        collapsedSelection = null
        delegate.setClipEntry(
            if (clipEntry == null || source == null) clipEntry else {
                draftClipEntry(source.text.subSequence(source.range.min, source.range.max).toString())
            },
        )
    }

    private fun TextRange.crossesWindow(window: TextRange): Boolean =
        !collapsed && (min < window.start || max > window.end)

    private data class Selection(val text: CharSequence, val range: TextRange)
}

@OptIn(ExperimentalComposeUiApi::class)
internal expect fun draftClipEntry(text: String): ClipEntry
