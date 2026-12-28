package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.TextRange

/**
 * Compose records the first letter replacing a selection separately from the following typing.
 * Remember just the boundaries of that pair. Compose owns the text, both directed selections,
 * and the undo/redo stacks, including edits made outside InputTransformation.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class ComposerUndo(private val state: TextFieldState) {

    private val replacements = ArrayDeque<Replacement>()
    private var typing: Replacement? = null
    private var pasting = false

    fun beforePaste() {
        typing = null
        pasting = true
    }

    fun onInput(buffer: TextFieldBuffer): Unit = with(buffer) {
        val previous = typing
        typing = null
        if (changes.changeCount == 0) return
        val paste = pasting
        pasting = false
        if (paste || state.composition != null || !isSingleCharacterEdit()) return
        if (!originalSelection.collapsed) {
            typing = Replacement(originalText.mark(), originalSelection, asCharSequence().mark(), selection)
        } else if (previous != null && previous.continues(originalText, originalSelection)) {
            if (previous.after == previous.first) {
                if (replacements.size == MaxReplacements) replacements.removeFirst()
                replacements.addLast(previous)
            }
            previous.after = asCharSequence().mark()
            typing = previous
        }
    }

    private fun TextFieldBuffer.isSingleCharacterEdit(): Boolean {
        if (changes.changeCount != 1 || !selection.collapsed) return false
        val added = changes.getRange(0)
        val removed = changes.getOriginalRange(0)
        val atSelection = removed.min == originalSelection.min && removed.max == originalSelection.max
        val typed = added.length == 1 && charAt(added.min) !in "\r\n"
        return atSelection && typed && added.max == selection.end
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.isAltPressed || event.isCtrlPressed == event.isMetaPressed) return false
        typing = null
        val controlY = event.key == Key.Y && event.isCtrlPressed && !event.isShiftPressed
        val shortcut = event.key == Key.Z || controlY
        if (shortcut) applyHistory(redo = event.isShiftPressed || controlY)
        return shortcut
    }

    private fun applyHistory(redo: Boolean) {
        val undo = state.undoState
        // A new edit invalidates native redo, including when it came from state.edit.
        if (!undo.canRedo) replacements.removeAll { it.undone }
        val from = state.text.mark()
        if (!step(redo)) return
        val restored = state.text.mark()
        val pair = replacements.lastOrNull {
            val start = if (redo) it.before else it.after
            it.undone == redo && from == start && it.atBoundary(restored, state.selection)
        } ?: return
        // Deleting and pasting the same letter can reproduce an older boundary.
        // Only keep the second step if it restores the complete replacement.
        if (step(redo)) {
            if (pair.matches(redo, state.text.mark(), state.selection)) pair.undone = !redo
            else step(!redo)
        }
    }

    private fun step(redo: Boolean): Boolean {
        val undo = state.undoState
        val available = if (redo) undo.canRedo else undo.canUndo
        if (available) {
            if (redo) undo.redo() else undo.undo()
        }
        return available
    }

    private class Replacement(
        val before: Mark,
        private val original: TextRange,
        val first: Mark,
        private val caret: TextRange,
    ) {
        var after = first
        var undone = false

        fun atBoundary(text: Mark, selection: TextRange): Boolean = text == first && selection == caret

        fun matches(redo: Boolean, text: Mark, selection: TextRange) = if (redo) {
            text == after && selection == TextRange(caret.end + after.length - first.length)
        } else text == before && selection == original

        fun continues(text: CharSequence, selection: TextRange): Boolean =
            selection.end == caret.end + after.length - first.length && text.mark() == after
    }

    private data class Mark(val length: Int, val hash: Int)

    private companion object {
        // Compose retains at most 100 operations. Each pair occupies two.
        const val MaxReplacements = 50
        const val HashMultiplier = 31

        fun CharSequence.mark(): Mark {
            // A TextFieldBuffer exposes a mutable gap buffer. Avoid allocating a copy of the draft.
            val hash = if (this is String) hashCode() else fold(0) { sum, char -> HashMultiplier * sum + char.code }
            return Mark(length, hash)
        }
    }
}
