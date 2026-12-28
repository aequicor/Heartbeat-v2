package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.ResolvedTextDirection

internal fun TextFieldState.navigateComposerWord(
    event: KeyEvent,
    preview: ComposerDraftProjection,
    decorations: List<MarkdownDecoration>,
    layout: () -> TextLayoutResult?,
    readOnly: Boolean,
    blocks: ComposerBlocks,
): Boolean {
    val left = event.wordDirectionLeft() ?: return false
    val previous = selection
    val caret = preview.displayOffset(previous.end, previous)
    val display = preview.displayText(previous)
    val measured = layout()?.takeIf { it.layoutInput.text.text == display }
    val proposed = event.wordRange(text.toString(), previous, left, measured, caret) { backward, extend ->
        val start = if (!backward && !event.deletesWord) {
            decorations.nextListContent(text, previous.end)?.let { preview.displayOffset(it, previous) }
        } else null
        val edge = display.composerWordEdge(start ?: caret, backward, measured)
        val range = preview.wordSelection(previous, edge, backward, extend)
        if (extend) range.includeVisibleMarker(decorations) else range
    }
    // Source-based shortcuts can otherwise stop between the newline and the hanging indent.
    val adjusted = decorations.listBreakContaining(proposed.end)?.let { span ->
        val edge = if (proposed.end < previous.end) span.first else span.last + 1
        if (proposed.collapsed) TextRange(edge) else TextRange(proposed.start, edge)
    } ?: proposed
    val next = blocks.atomicRange(adjusted, decorations)
    if (!event.deletesWord) {
        edit { selection = next }
    } else if (!readOnly && !next.collapsed) {
        edit {
            replace(next.min, next.max, "")
            selection = TextRange(next.min)
            renumberDeletedItems(next)
        }
    }
    return true
}

internal fun TextFieldValue.composerWordEdit(
    event: KeyEvent,
    transformation: VisualTransformation,
    layout: TextLayoutResult,
    readOnly: Boolean,
): TextFieldValue? {
    val left = event.wordDirectionLeft() ?: return null
    val mapping = transformation.filter(annotatedString).offsetMapping
    val caret = mapping.originalToTransformed(selection.end)
    val next = event.wordRange(text, selection, left, layout, caret) { backward, extend ->
        val edge = layout.layoutInput.text.text.composerWordEdge(caret, backward, layout)
        val target = mapping.transformedToOriginal(edge)
        if (extend) TextRange(selection.start, target) else TextRange(target)
    }
    return when {
        !event.deletesWord -> copy(selection = next)
        readOnly || next.collapsed -> this
        else -> copy(
            annotatedString = annotatedString.subSequence(0, next.min) +
                annotatedString.subSequence(next.max, text.length),
            selection = TextRange(next.min),
        )
    }
}

private fun KeyEvent.wordDirectionLeft(): Boolean? {
    if (isAltPressed || isCtrlPressed == isMetaPressed) return null
    return when (key) {
        Key.DirectionLeft, Key.NumPadDirectionLeft, Key.Backspace -> true
        Key.DirectionRight, Key.NumPadDirectionRight, Key.Delete, Key.NumPadDelete -> false
        else -> null
    }
}

private val KeyEvent.deletesWord: Boolean
    get() = key == Key.Backspace || key == Key.Delete || key == Key.NumPadDelete

private inline fun KeyEvent.wordRange(
    source: String,
    previous: TextRange,
    left: Boolean,
    layout: TextLayoutResult?,
    caret: Int,
    projected: (backward: Boolean, extend: Boolean) -> TextRange,
): TextRange {
    val delete = deletesWord
    if (delete && !previous.collapsed) return previous
    val backward = if (delete) left else left != (layout?.getParagraphDirection(caret) == ResolvedTextDirection.Rtl)
    val extend = delete || isShiftPressed
    val stop = source.composerSourceStop(previous.end, backward, extend, delete)
    val next = when {
        stop == null -> projected(backward, extend)
        extend -> TextRange(previous.start, stop)
        else -> TextRange(stop)
    }
    return when {
        delete -> if (source.protectsComposerBreak(next)) previous else next
        // Reversing direction should collapse a selection before extending past the anchor.
        extend && !previous.collapsed && previous.reversed != next.reversed -> TextRange(previous.start)
        else -> next
    }
}

private fun ComposerDraftProjection.wordSelection(
    previous: TextRange,
    edge: Int,
    backward: Boolean,
    extend: Boolean,
): TextRange {
    val chip = displayLinks(previous).firstOrNull { edge > it.start && edge < it.end }
    val offset = if (backward) chip?.start ?: edge else chip?.end ?: edge
    // A single visible stop can cover a whole delimiter or URL. Place a bare caret next to
    // the letters. When extending, include the pair if the selection spans the whole construct.
    val right = sourceOffset(offset, previous)
    val before = if (offset == 0) window.start else sourceOffset(offset - 1, previous) + 1
    val left = if (displayOffset(before, previous) == offset) before else right
    if (!extend) return TextRange(if (backward) right else left)
    val range = TextRange(previous.start, if (backward) left else right)
    return TextRange(previous.start, visibleRange(range, previous).end)
}

// Starting just outside a revealed **word** already selects one delimiter. Include its mate.
private fun TextRange.includeVisibleMarker(decorations: List<MarkdownDecoration>): TextRange {
    val marker = decorations.firstOrNull {
        val syntax = it.construct
        val span = it.reveal
        if (!it.isInlineDelimiter() || start > span.first && start < span.last) return@firstOrNull false
        val atOpening = end == syntax.last + 1 && syntax.first == span.first
        val atClosing = end == syntax.first && syntax.last + 1 == span.last
        atOpening || atClosing
    } ?: return this
    // Heading prefixes and code fences are independently editable, unlike paired inline delimiters.
    val paired = decorations.any { it !== marker && it.reveal == marker.reveal && it.isInlineDelimiter() }
    val edge = if (marker.construct.first == marker.reveal.first) marker.reveal.first else marker.reveal.last
    return if (paired) TextRange(start, edge) else this
}

private fun MarkdownDecoration.isInlineDelimiter() =
    !construct.isEmpty() && text.isEmpty() && styleRange == null && codeSurface == null

// List syntax is editable character by character. For a forward word command crossing
// a line boundary, traverse the entire prefix and find the first word of the item.
private fun List<MarkdownDecoration>.nextListContent(text: CharSequence, offset: Int): Int? {
    val decoration = firstOrNull { it.listMarker && it.construct.first >= offset } ?: return null
    val marker = decoration.styleRange ?: decoration.construct
    return (marker.last + 1).takeIf { (offset until marker.first).all { pos -> text[pos].isWhitespace() } }
}
