package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

internal fun Modifier.retainMarkdownThroughGesture(
    state: TextFieldState,
    readOnly: Boolean,
    onWord: (TextRange?) -> Unit,
    onOpen: (String) -> Unit,
    onLongPress: (String, Offset) -> Unit,
    onMarkerHold: (Offset, Int) -> Unit,
    update: (TextRange?, Offset?) -> ComposerGestureHit?,
): Modifier = pointerInput(state, readOnly) {
    val clicks = ComposerGesture(viewConfiguration)
    awaitEachGesture {
        val down = awaitComposerPress()
        val modifiers = currentEvent.keyboardModifiers
        val follow = modifiers.isCtrlPressed || modifiers.isMetaPressed
        val original = state.selection
        val source = state.text
        val hit = update(original, down.position)
        val simple = acceptsComposerClick(down, hit)
        onWord(clicks.press(down, hit, simple && !follow))
        try {
            val up = awaitComposerRelease(down, onWord) {
                if (down.type == PointerType.Mouse && !modifiers.isShiftPressed && state.text == source) {
                    hit?.restoreDragAnchor(state)
                }
            }
            if (up == null) clicks.cancel()
            if (up != null && simple && state.text == source) {
                val held = up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                if (held) hit?.heldMarker(down, readOnly, onMarkerHold)
                hit?.activate(state, original, readOnly, follow, held, onOpen) { url ->
                    if (down.type != PointerType.Mouse) onLongPress(url, down.position)
                }
            }
        } finally {
            onWord(null)
            update(null, null)
        }
    }
}

// Foundation's awaitFirstDown ignores macOS Control + click because its buttons
// mask only reports a secondary press. Accept the physical primary button too.
private suspend fun AwaitPointerEventScope.awaitComposerPress(): PointerInputChange {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
        if (down.type != PointerType.Mouse || event.buttons.isPrimaryPressed || event.isComposerControlClick()) {
            return down
        }
    }
}

private fun AwaitPointerEventScope.acceptsComposerClick(
    down: PointerInputChange,
    hit: ComposerGestureHit?,
): Boolean {
    val modifiers = currentEvent.keyboardModifiers
    return when {
        modifiers.isShiftPressed || modifiers.isAltPressed -> false
        hit?.url != null && currentEvent.isComposerControlClick() -> {
            down.consume() // Suppress the context menu just for a modified link click.
            true
        }
        else -> down.type != PointerType.Mouse || currentEvent.buttons.isPrimaryPressed
    }
}

private fun ComposerGestureHit.heldMarker(
    down: PointerInputChange,
    readOnly: Boolean,
    onMarkerHold: (Offset, Int) -> Unit,
) {
    if (down.type != PointerType.Mouse && !readOnly && listMarker != null) onMarkerHold(down.position, listMarker)
}

private fun ComposerGestureHit.activate(
    state: TextFieldState,
    original: TextRange,
    readOnly: Boolean,
    follow: Boolean,
    held: Boolean,
    onOpen: (String) -> Unit,
    onLongPress: (String) -> Unit,
) {
    when {
        held && url != null -> onLongPress(url)
        follow && url != null -> {
            state.edit { selection = original }
            onOpen(url)
        }
        held || follow -> Unit
        task != null && !readOnly -> {
            state.edit { selection = original }
            state.toggleComposerTask(task)
        }
    }
}

// The second click can be over a revealed delimiter. Resolve it against the
// first press. Only the initial mouse-down overrides native selection.
private class ComposerGesture(private val config: ViewConfiguration) {
    private var previous: PointerInputChange? = null
    private var first: ComposerGestureHit? = null
    private var count = 0

    fun press(down: PointerInputChange, hit: ComposerGestureHit?, plain: Boolean): TextRange? {
        val last = previous
        val consecutive = last != null && down.uptimeMillis - last.uptimeMillis < config.doubleTapTimeoutMillis &&
            (down.position - last.position).getDistance() < config.touchSlop
        count = if (consecutive && plain) count + 1 else 1
        if (count == 1) first = hit
        previous = down.takeIf { plain }
        return when (count) {
            2 -> first?.word
            TripleClick -> first?.line
            else -> null
        }
    }

    fun cancel() {
        previous = null
    }

    private companion object {
        const val TripleClick = 3
    }
}

// Desktop can normalize a backward selection on mouse-up. Keep its exact
// Markdown endpoints and restore the active end for the next Shift command.
private fun ComposerGestureHit.restoreDragAnchor(state: TextFieldState) {
    val range = state.selection
    if (!range.collapsed && !range.reversed && anchor >= range.max) {
        state.edit { selection = TextRange(range.max, range.min) }
    }
}

private suspend fun AwaitPointerEventScope.awaitComposerRelease(
    down: PointerInputChange,
    onWord: (TextRange?) -> Unit,
    onDragEnd: () -> Unit,
): PointerInputChange? {
    val slop = if (down.type == PointerType.Mouse) 0f else viewConfiguration.touchSlop
    var drag = false
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Final)
        onWord(null)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (event.changes.size > 1 || (change.position - down.position).getDistance() > slop) drag = true
        if (!change.pressed) {
            if (drag) onDragEnd()
            return change.takeUnless { drag }
        }
    }
}

// Skia may report the following paragraph after a click past the last character.
// The exact trailing edge of a glyph still belongs to it, unlike the blank space beyond.
internal fun TextLayoutResult.paragraphEndAt(point: Offset): Int? {
    val line = getLineForVerticalPosition(point.y)
    val text = layoutInput.text
    if (point.x <= getLineRight(line)) {
        val stop = getOffsetForPosition(point)
        val overSpace = text.text.getOrNull(stop)?.isWhitespace() == true
        return stop.takeIf { overSpace && point.x > getCursorRect(stop).left }
    }
    val end = if (line == lineCount - 1) text.length else getLineStart(line + 1)
    val boundary = text.paragraphStyles.any { it.start == end || it.end == end }
    return when {
        text.text.getOrNull(end - 1) == '\n' -> end - 1
        boundary && text.text.getOrNull(end - 1) == ' ' && line < lineCount - 1 -> end - 1
        else -> end
    }
}
