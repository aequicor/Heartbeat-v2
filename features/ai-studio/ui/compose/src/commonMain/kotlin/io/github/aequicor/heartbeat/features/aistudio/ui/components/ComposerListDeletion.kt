package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** Work from the original list, before removing its markers changes Markdown ownership. */
internal fun TextFieldBuffer.renumberDeletedItems(range: TextRange) {
    if (!removesMarker(range)) return
    val source = originalText.toString()
    val document = ComposerListDocument(source)
    val items = document.removedMarkers(source, range)
    val last = items.lastOrNull()
    val deletion = if (originalSelection.collapsed) range else source.wholeListRows(range, document)
    if (last == null && deletion == range) return
    // Apply the suffix edits at their original offsets, then remove the selection
    // in the same transaction so Undo also restores its direction.
    revertAllChanges()
    if (last != null) document.renumber(last, -items.size, this)
    replace(deletion.min, deletion.max, "")
    selection = TextRange(deletion.min)
}

// A triple click or Shift+End selects the row without its separator. Take
// exactly one separator, preferring the one after the row so the caret stays put.
private fun String.wholeListRows(range: TextRange, document: ComposerListDocument): TextRange {
    val start = lineAt(range.min)
    val first = document.at(start)
    val last = lineAt(range.max)
    val rows = first?.line == start && range.min <= first.start && document.at(last) != null
    if (!rows || range.max != listLineEnd(last) || getOrNull(range.max - 1) == '\n') return range
    val end = afterLine(last)
    val previous = if (range.max == length) lineBreakLengthBefore(start) else 0
    return TextRange(start - previous, end)
}

private fun TextFieldBuffer.removesMarker(range: TextRange): Boolean {
    if (range.collapsed || length != originalText.length - range.length) return false
    val head = originalText[range.min]
    return head in "-*+> \t" || (range.min + 1 until range.max).any { index ->
        (originalText[index] == ')' || originalText[index] == '.') && originalText[index - 1].isLetterOrDigit()
    }
}

private fun ComposerListDocument.removedMarkers(source: String, range: TextRange): List<ComposerListItem> {
    val run = mutableListOf<ComposerListItem>()
    var line = source.lineAt(range.min)
    while (line < range.max) {
        val row = at(line)?.takeIf { it.line == line && it.number != null }
        if (row != null && row.start >= range.min &&
            row.start + row.marker.length <= range.max
        ) {
            run.includeSibling(row)
        }
        line = source.afterLine(line)
    }
    return run
}

private fun MutableList<ComposerListItem>.includeSibling(row: ComposerListItem) {
    val previous = lastOrNull()
    if (previous != null) {
        if (row.depth > previous.depth) return
        val sameStyle = row.depth == previous.depth && row.quote == previous.quote &&
            row.marker.last() == previous.marker.last()
        if (!sameStyle || row.style != previous.style || row.number != checkNotNull(previous.number) + 1) clear()
    }
    add(row)
}
