package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraPlantUmlEditor
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Undo history of the source field. A continuous typing burst is a single step: the state before the
 * burst is pushed once, and later characters extend the same step.
 */
internal data class PlantUmlEditHistory(
    val value: TextFieldValue,
    private val undoStack: List<TextFieldValue> = listOf(),
    private val redoStack: List<TextFieldValue> = listOf(),
    private val lastEdit: TimeMark? = null,
) {

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun edit(next: TextFieldValue, force: Boolean = false): PlantUmlEditHistory {
        if (next.text == value.text) {
            return copy(value = next, lastEdit = lastEdit.takeIf { next.selection == value.selection })
        }
        val now = TimeSource.Monotonic.markNow()
        val continuesBurst = !force && lastEdit != null &&
            lastEdit.elapsedNow().inWholeMilliseconds < HbAuroraPlantUmlEditor.TypingHistoryWindowMs &&
            isSingleCharacterEdit(value, next)
        val undo = if (continuesBurst) {
            undoStack
        } else {
            (undoStack + value.copy(composition = null)).takeLast(HbAuroraPlantUmlEditor.HistoryLimit)
        }
        return copy(value = next, undoStack = undo, redoStack = listOf(), lastEdit = now.takeUnless { force })
    }

    fun undo(): PlantUmlEditHistory {
        val previous = undoStack.lastOrNull() ?: return this
        return copy(
            value = previous,
            undoStack = undoStack.dropLast(1),
            redoStack = (redoStack + value.copy(composition = null)).takeLast(HbAuroraPlantUmlEditor.HistoryLimit),
            lastEdit = null,
        )
    }

    fun redo(): PlantUmlEditHistory {
        val next = redoStack.lastOrNull() ?: return this
        return copy(
            value = next,
            undoStack = (undoStack + value.copy(composition = null)).takeLast(HbAuroraPlantUmlEditor.HistoryLimit),
            redoStack = redoStack.dropLast(1),
            lastEdit = null,
        )
    }
}

private fun isSingleCharacterEdit(previous: TextFieldValue, next: TextFieldValue): Boolean {
    if (!previous.selection.collapsed || !next.selection.collapsed) return false
    val at = previous.selection.end
    val caret = next.selection.end
    return when (next.text.length - previous.text.length) {
        1 -> caret == at + 1 && next.text.regionMatches(0, previous.text, 0, at) &&
            next.text.regionMatches(at + 1, previous.text, at, previous.text.length - at)
        -1 -> caret in (at - 1)..at && caret in previous.text.indices &&
            previous.text.removeRange(caret, caret + 1) == next.text
        else -> false
    }
}

/** Inserts [snippet] as a separate line and keeps the surrounding text intact. */
internal fun TextFieldValue.insertPlantUml(snippet: PlantUmlSnippet): TextFieldValue {
    val start = if (selection.collapsed) insertionPoint() else selection.min
    val end = if (selection.collapsed) start else selection.max
    val before = text.substring(0, start)
    val after = text.substring(end)
    val leading = if (before.isEmpty() || before.endsWith('\n')) "" else "\n"
    val trailing = if (after.startsWith('\n')) "" else "\n"
    val snippetStart = before.length + leading.length
    val caret = (snippetStart + snippet.caretOffset.coerceIn(0, snippet.text.length))
    val selectionEnd = (snippetStart + snippet.selectionEndOffset.coerceIn(0, snippet.text.length))
        .coerceAtLeast(caret)
    return copy(
        text = before + leading + snippet.text + trailing + after,
        selection = TextRange(caret, selectionEnd),
        composition = null,
    )
}

internal fun initialPlantUmlValue(source: String): TextFieldValue {
    val text = normalizePlantUmlSource(source)
    val caret = PlantUmlEnd.find(text)?.range?.first ?: text.length
    return TextFieldValue(text, TextRange(caret))
}

private fun TextFieldValue.insertionPoint(): Int {
    val caret = selection.start
    val lineStart = text.lastIndexOf('\n', caret - 1) + 1
    val lineEnd = text.indexOf('\n', caret).takeUnless { it == -1 } ?: text.length
    val closing = PlantUmlEnd.find(text)?.range?.first
    return when {
        closing != null && caret >= closing -> closing
        caret == lineStart -> caret
        else -> lineEnd
    }
}

/** Line endings are normalized before editing: the editor always produces a single line-feed dialect. */
internal fun normalizePlantUmlSource(source: String): String = source.replace("\r\n", "\n").replace('\r', '\n')

private val PlantUmlEnd = Regex("""(?im)^[ \t]*@end\w+\b""")
