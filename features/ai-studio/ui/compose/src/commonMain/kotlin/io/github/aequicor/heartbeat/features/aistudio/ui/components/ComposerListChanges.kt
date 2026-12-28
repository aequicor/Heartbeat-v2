package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** Collect non-overlapping edits against one snapshot, then apply them from the end.
 * A moved subtree keeps its text and the relative offsets of both selection ends. */
internal class ComposerListChanges(private val document: ComposerListDocument) {
    private val source = document.source
    private val edits = mutableMapOf<Int, Change>()
    private val children by lazy { document.items.groupBy { document.parentOf(it) } }

    fun rewrite(
        row: ComposerListItem,
        marker: String,
        depth: Int = row.depth,
        task: String = row.task,
    ) {
        val prefix = " ".repeat(depth) + marker + row.space.ifEmpty { " " } + task
        val start = row.line + row.quote.length
        val extra = prefix.length - (row.content - start)
        edits[start] = Change(start, row.content, prefix)
        if (extra != 0) {
            for (line in document.groupLines(row, TextRange(row.content)).drop(1)) {
                val at = line + row.quote.length
                val indent = source.listIndent(line, row.quote)
                val delta = if (document.at(line) === row) extra else extra + row.task.length - task.length
                val shifted = (indent.columns() + delta).coerceAtLeast(0)
                edits[at] = Change(at, at + indent.length, " ".repeat(shifted))
            }
        }
        val token = marker.dropLast(1)
        val numeric = token.isNotEmpty() && token.all { it.isDigit() || it == '.' }
        if (token != row.token && numeric) {
            children[row].orEmpty().filter { it.style == ComposerListStyle.Path }.forEach { child ->
                val next = token + "." + child.token.substringAfterLast('.') + child.marker.last()
                val delta = extra + row.task.length - task.length
                rewrite(child, next, (child.depth + delta).coerceAtLeast(0))
            }
        }
    }

    fun applyTo(buffer: TextFieldBuffer) {
        var anchor = buffer.selection.start
        var caret = buffer.selection.end
        for (change in edits.values.sortedByDescending { it.start }) {
            if (source.substring(change.start, change.end) == change.text) continue
            buffer.replace(change.start, change.end, change.text)
            anchor = change.map(anchor)
            caret = change.map(caret)
        }
        buffer.selection = TextRange(anchor, caret)
    }

    private class Change(val start: Int, val end: Int, val text: String) {
        fun map(offset: Int): Int = when {
            offset <= start -> offset
            offset < end -> start + minOf(offset - start, text.length)
            else -> offset + text.length - (end - start)
        }
    }
}
