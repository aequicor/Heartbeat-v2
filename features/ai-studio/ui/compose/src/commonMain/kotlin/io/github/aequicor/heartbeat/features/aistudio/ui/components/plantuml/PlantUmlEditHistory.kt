package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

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
    private val undoStack: List<TextFieldValue> = emptyList(),
    private val redoStack: List<TextFieldValue> = emptyList(),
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
        return copy(value = next, undoStack = undo, redoStack = emptyList(), lastEdit = now.takeUnless { force })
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
    if (next.text.length == previous.text.length + 1 && next.selection.end == at + 1) {
        return next.text.regionMatches(0, previous.text, 0, at) &&
            next.text.regionMatches(at + 1, previous.text, at, previous.text.length - at)
    }
    if (next.text.length != previous.text.length - 1) return false
    if (next.selection.end != at - 1 && next.selection.end != at) return false
    val removed = if (next.selection.end == at - 1) at - 1 else at
    return removed in 0 until previous.text.length &&
        previous.text.removeRange(removed, removed + 1) == next.text
}
