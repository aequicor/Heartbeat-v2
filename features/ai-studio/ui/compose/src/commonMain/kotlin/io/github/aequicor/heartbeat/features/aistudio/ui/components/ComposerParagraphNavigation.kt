package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

internal expect fun KeyEvent.hasComposerParagraphModifier(): Boolean

/** ParagraphStyle supplies some visual breaks, so Compose cannot find them by scanning the preview for LF. */
internal fun TextFieldState.navigateComposerParagraph(
    event: KeyEvent,
    layout: () -> TextLayoutResult?,
    blocks: ComposerBlocks,
    decorations: List<MarkdownDecoration>,
): Boolean {
    val previous = when (event.key) {
        Key.DirectionUp, Key.NumPadDirectionUp -> true
        Key.DirectionDown, Key.NumPadDirectionDown -> false
        else -> null
    }
    if (previous == null || !event.hasComposerParagraphModifier() ||
        layout()?.layoutInput?.text?.paragraphStyles.isNullOrEmpty()
    ) return false

    // Match Compose's choice of the near edge for each direction and preserve the Shift anchor.
    val target = if (previous) {
        text.previousParagraphStart(selection.min, decorations)
    } else text.nextParagraphEnd(selection.max)
    val proposed = if (event.isShiftPressed) TextRange(selection.start, target) else TextRange(target)
    val next = blocks.atomicRange(proposed, decorations)
    edit { selection = next }
    return true
}

private fun CharSequence.previousParagraphStart(offset: Int, decorations: List<MarkdownDecoration>): Int {
    val current = lastIndexOf('\n', offset - 1) + 1
    val content = decorations.listContentStart(current)
    if (offset > content) return content
    val previous = lastIndexOf('\n', current - 2) + 1
    return decorations.listContentStart(previous)
}

private fun CharSequence.nextParagraphEnd(offset: Int): Int {
    val start = when {
        getOrNull(offset) == '\n' -> offset + 1
        getOrNull(offset) == '\r' && getOrNull(offset + 1) == '\n' -> offset + 2
        else -> offset
    }
    val newline = indexOf('\n', start)
    return when {
        newline < 0 -> length
        getOrNull(newline - 1) == '\r' -> newline - 1
        else -> newline
    }
}
