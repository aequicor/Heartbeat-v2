package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange

/** Snapshot of one context-menu invocation. Its range is independent of popup focus. */
internal class ComposerListFormat(
    private val state: TextFieldState,
    private val editing: ComposerListEditing,
    val document: ComposerListDocument,
    val row: ComposerListItem,
) {
    val selection = state.selection
    val style get() = row.style

    fun restore() {
        if (state.text.toString() == document.source && state.selection != selection) {
            state.edit { this.selection = this@ComposerListFormat.selection }
        }
    }

    fun removeChecks() {
        if (state.text.toString() != document.source) return
        val changes = ComposerListChanges(document)
        for (item in group(style, restart = false)) {
            if (item.checkbox != null) changes.rewrite(item, item.marker, task = "")
        }
        restore()
        state.edit { changes.applyTo(this) }
    }

    fun changeDelimiter(delimiter: Char) {
        if (state.text.toString() != document.source) return
        val changes = ComposerListChanges(document)
        for (item in group(style, restart = false)) {
            changes.rewrite(item, item.token + delimiter)
        }
        restore()
        state.edit { changes.applyTo(this) }
    }

    fun setStart(input: String): Boolean {
        val text = input.trim().removeSuffix(".").removeSuffix(")")
        val start = text.toIntOrNull() ?: style.parse(text)
        return style.ordered && start != null && style.format(start) != null && change(style, start)
    }

    fun change(target: ComposerListStyle, start: Int? = null): Boolean {
        val items = group(target, start != null)
        val ambiguous = row.token.equals("i", true) && target != style
        val initial = if (ambiguous) target.parse(row.token) else null
        val first = start ?: initial ?: 1
        val series = if (start == null && !ambiguous) target.delimiter else row.marker.last()
        val prefix = if (target == ComposerListStyle.Path) ancestorPath() else ""
        val last = first + items.lastIndex
        if (prefix == null || state.text.toString() != document.source || target.format(last) == null) return false
        val changes = ComposerListChanges(document)
        for ((index, item) in items.withIndex()) {
            val marker = if (target.ordered) {
                pathPrefix(prefix) + checkNotNull(target.format(first + index)) + series
            } else "-"
            val task = item.taskFor(target)
            changes.rewrite(item, marker, task = task)
        }
        restore()
        state.edit { changes.applyTo(this) }
        if (start == null) editing.recordStyle(items.first(), target)
        return true
    }

    private fun group(target: ComposerListStyle, restart: Boolean): List<ComposerListItem> {
        val siblings = document.siblings(row)
        val at = siblings.indexOf(row)
        val selected = !selection.collapsed && selection.min < document.source.afterLine(row.line) &&
            selection.max > row.line
        if (selected && !restart) {
            return siblings.filter { selection.min < document.source.afterLine(it.line) && selection.max > it.line }
        }
        val ambiguous = row.token.equals("i", ignoreCase = true) && target != style
        var first = at
        var end = at
        if (!restart && !ambiguous) {
            while (first > 0 && adjacent(siblings[first - 1], siblings[first])) first--
        }
        while (end < siblings.lastIndex && adjacent(siblings[end], siblings[end + 1])) end++
        return siblings.subList(first, end + 1)
    }

    private fun adjacent(a: ComposerListItem, b: ComposerListItem): Boolean {
        val same = a.style == b.style && a.marker.last() == b.marker.last() && a.path == b.path
        val next = a.number?.plus(1)
        return same && next == b.number && document.previousSibling(b) === a
    }

    private fun ancestorPath(): String? {
        val path = mutableListOf<Int>()
        var parent = document.parentOf(row)
        while (parent != null) {
            path += parent.number ?: return null
            parent = document.parentOf(parent)
        }
        return path.asReversed().joinToString(".")
    }
}

private fun ComposerListItem.taskFor(target: ComposerListStyle) =
    if (target == ComposerListStyle.Task && task.isEmpty()) "[ ] " else task
