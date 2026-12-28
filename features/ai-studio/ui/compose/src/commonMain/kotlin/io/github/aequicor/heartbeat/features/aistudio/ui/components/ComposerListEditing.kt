package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.TextRange

/** One structural command is one edit, including changes to following numbers. */
internal class ComposerListEditing(
    private val state: TextFieldState,
    store: ComposerListChoiceStore? = null,
) {
    val choices = ComposerListChoices(store, state.text.toString())
    var overflow by mutableStateOf<ComposerListItem?>(null)
    private var inserted: NewItem? = null
    private var automaticSpace by mutableStateOf<TextRange?>(null)
    private val schemes = mutableMapOf<Int, ComposerListStyle>()

    fun formatAt(offset: Int): ComposerListFormat? {
        val text = state.text.toString()
        val document = ComposerListDocument(text, choices.update(text), text.lineAt(offset))
        val row = document.at(offset) ?: return null
        return ComposerListFormat(state, this, document, row).takeIf { offset in row.start until row.content }
    }

    fun recordStyle(row: ComposerListItem, target: ComposerListStyle) {
        choices.set(state.text.toString(), row.line, target)
        if (row.level == 0) {
            if (target == ComposerListStyle.Decimal || target == ComposerListStyle.Path) schemes[row.line] = target
            else schemes.remove(row.line)
        }
    }

    fun preferred(document: ComposerListDocument, row: ComposerListItem): ComposerListStyle? {
        if (schemes.isEmpty()) return null
        var root = row
        while (true) root = document.parentOf(root) ?: break
        while (root.line !in schemes) root = document.previousSibling(root) ?: break
        return schemes[root.line]
    }

    fun automatic(document: ComposerListDocument, row: ComposerListItem) {
        var root = row
        while (true) root = document.parentOf(root) ?: break
        while (true) {
            schemes.remove(root.line)
            root = document.previousSibling(root) ?: break
        }
        choices.set(state.text.toString(), row.line, null)
    }

    fun pendingDecimalSpace(source: String): Int? {
        val caret = automaticSpace?.end ?: return null
        return (caret - 1).takeIf { source.startsWith(". ", caret - 2) && state.selection == automaticSpace }
    }

    fun onKey(event: KeyEvent): Boolean {
        val previous = inserted
        inserted = null
        if (state.composition != null || !event.isListCommand()) return false
        return if (event.key == Key.Backspace && previous != null && previous.matches(state)) {
            state.edit { previous.remove(this) }
            true
        } else state.editListCommand(event, state.text.toString())
    }

    // A platform text service can delete the final space directly without a KeyDown.
    // Reuse the keyboard edit only for a single backward deletion at the inserted prefix.
    fun onInput(buffer: TextFieldBuffer) = with(buffer) {
        val pending = automaticSpace
        automaticSpace = null
        if (state.composition == null) {
            if (pending == originalSelection && resolveAutomaticSpace()) return@with
            completeOrderedMarker { automaticSpace = selection }
        }
        val item = inserted ?: return@with
        if (item.matches(state) && deletedBeforeCaret()) {
            revertAllChanges()
            item.remove(this)
            inserted = null
        }
    }

    // Desktop IME reports a replacement of the entire buffer even for one Backspace.
    private fun TextFieldBuffer.deletedBeforeCaret(): Boolean {
        val end = originalSelection.end
        if (end == 0 || length != originalText.length - 1 || selection != TextRange(end - 1)) return false
        val next = asCharSequence()
        return next.subSequence(0, end - 1).contentEquals(originalText.subSequence(0, end - 1)) &&
            next.subSequence(end - 1, length).contentEquals(originalText.subSequence(end, originalText.length))
    }

    private fun TextFieldState.editListCommand(event: KeyEvent, source: String): Boolean {
        if (!isStructuralPosition(source, event.key)) return false
        val document = ComposerListDocument(source, choices.update(source))
        val row = document.at(selection.min)
        val line = source.lineAt(selection.min)
        val handled = when {
            row == null -> false
            event.key == Key.Tab -> {
                val move = ComposerListMove(document, row, selection)
                edit {
                    if (event.isShiftPressed) move.outdent(this) else move.indent(this, preferred(document, row))
                }
                true
            }
            event.key == Key.Backspace && row.line != line -> false
            event.key == Key.Backspace -> {
                edit { leaveList(document, row, selection.end) }
                true
            }
            document.opensFence(line) -> false
            selection.min < row.content || selection.max > source.listLineEnd(line) -> false
            else -> {
                continueList(document, row, event.isAltPressed)
                true
            }
        }
        overflow = document.overflow
        return handled
    }

    private fun TextFieldState.continueList(document: ComposerListDocument, row: ComposerListItem, within: Boolean) {
        if (!within && document.empty(row)) {
            edit { leaveList(document, row) }
            return
        }
        val number = row.number
        if (!within && number != null && row.style.format(number + 1) == null) {
            document.overflow = row
            return
        }
        val prefix = if (within) row.continuation() else row.nextPrefix()
        val newline = text.toString().listLineBreak(row.line)
        val marker = selection.min + newline.length + row.quote.length
        var shifted = 0
        edit {
            val start = selection.min
            val end = selection.max
            if (!within) shifted = document.renumber(row, 1, this)
            if (document.overflow == null) {
                replace(start, end, newline + prefix)
                selection = TextRange(start + newline.length + prefix.length)
            }
        }
        if (!within && row.depth == 0 && document.overflow == null) inserted = NewItem(text, marker, selection, shifted)
    }

    // Re-parsing cannot tell where a generated prefix ends if the suffix starts with
    // spaces or a checkbox. It also cannot tell a hand-written numbering gap from
    // a continuous sequence after the insertion has filled that gap.
    private class NewItem(
        val source: CharSequence,
        val marker: Int,
        val caret: TextRange,
        val shifted: Int,
    ) {
        fun matches(state: TextFieldState) = state.selection == caret && state.text === source

        fun remove(buffer: TextFieldBuffer) {
            if (shifted > 0) {
                val document = ComposerListDocument(source.toString())
                val row = document.at(marker)
                if (row != null) document.renumber(row, -1, buffer, shifted)
            }
            buffer.replace(marker, caret.end, "")
            buffer.selection = TextRange(marker)
        }
    }
}

private fun TextFieldState.isStructuralPosition(source: String, key: Key): Boolean {
    // A normal Backspace must not reparse a potentially large draft.
    val line = source.lineAt(selection.min)
    val item = ComposerListItem.at(source, line)
    if (key != Key.Backspace) {
        val first = source.getOrNull(line)
        return item != null || first == '>' || first?.isWhitespace() == true
    }
    return selection.collapsed && item?.afterMarker(selection.end) == true
}

private fun KeyEvent.isListCommand(): Boolean = !isMetaPressed && when (key) {
    Key.Enter, Key.NumPadEnter -> isShiftPressed || isCtrlPressed || isAltPressed
    Key.Tab -> !isCtrlPressed && !isAltPressed
    Key.Backspace -> !isCtrlPressed && !isAltPressed
    else -> false
}

internal fun TextFieldState.toggleComposerTask(marker: Int): Boolean {
    val row = ComposerListDocument(text.toString()).at(marker)
    val checkbox = row?.takeIf { marker in it.start until it.content }?.checkbox ?: return false
    val original = selection
    val value = if (text[checkbox] == ' ') "x" else " "
    edit {
        replace(checkbox, checkbox + 1, value)
        selection = original
    }
    return true
}

private fun TextFieldBuffer.leaveList(document: ComposerListDocument, row: ComposerListItem, end: Int = row.content) {
    val parent = document.parentOf(row)
    if (parent != null) {
        ComposerListMove(document, row, selection).outdent(this)
    } else {
        document.renumber(row, -1, this)
        val start = row.line + row.quote.length
        replace(start, end, "")
        selection = TextRange(start)
    }
}

// A manually confirmed space permits a numeric item ("1. 5 минут"). Only a
// digit typed immediately after the dot can turn the marker into a decimal.
private fun TextFieldBuffer.resolveAutomaticSpace(): Boolean {
    val at = originalSelection.end
    val added = length - originalText.length
    if (added <= 0 || selection != TextRange(at + added)) return false
    return when {
        added == 1 && charAt(at) == ' ' -> {
            revertAllChanges()
            true
        }
        originalText.getOrNull(at - 2) == '.' && charAt(at).isDigit() -> {
            replace(at - 1, at, "")
            selection = TextRange(at + added - 1)
            true
        }
        else -> false
    }
}

/** Complete only a newly typed ordered marker at the end of the line. */
private inline fun TextFieldBuffer.completeOrderedMarker(onInserted: () -> Unit) {
    val end = selection.end
    val added = length - originalText.length + originalSelection.length
    if (!selection.collapsed || added <= 0 || asCharSequence().getOrNull(end - 1) !in listOf(')', '.')) return
    val source = asCharSequence().toString()
    val line = source.lineAt(end)
    val marker = ComposerListItem.at(source, line) ?: return
    val numeric = marker.style == ComposerListStyle.Decimal || marker.style == ComposerListStyle.Path
    if (numeric && marker.start <= originalSelection.min && marker.content == end) {
        // A bare marker after prose can still be parsed as paragraph text. Check
        // ownership with a nonempty item, without adding that content to the draft.
        val candidate = source.replaceRange(end, end, " x")
        if (source.listLineEnd(line) == end && ComposerListDocument(candidate).at(line)?.line == line) {
            replace(end, end, " ")
            selection = TextRange(end + 1)
            onInserted()
        }
    }
}
