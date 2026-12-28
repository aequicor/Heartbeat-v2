package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextRange

/** A menu or an inactive window can take keyboard focus without leaving the draft. */
internal class ComposerFocus {
    var owner by mutableStateOf<TextFieldState?>(null)
    var field: LayoutCoordinates? = null
    private var chat: LayoutCoordinates? = null
    var hasKeyboardFocus = false

    fun observeChat(modifier: Modifier, manager: FocusManager): Modifier = modifier
        .onGloballyPositioned { chat = it }
        .pointerInput(this) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val input = field?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val window = chat?.takeIf { it.isAttached } ?: return@awaitEachGesture
                if (window.localToRoot(down.position) in input.boundsInRoot()) return@awaitEachGesture
                // Do not dismiss on a drag, a popup trigger or a consumed control click.
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                if ((up.position - down.position).getDistance() <= viewConfiguration.touchSlop && owner != null) {
                    if (hasKeyboardFocus) manager.clearFocus()
                    owner = null
                }
            }
        }
}

@Composable
internal fun rememberComposerEditing(
    state: TextFieldState,
    scroll: ScrollState,
    focused: Boolean,
    pressing: Boolean,
    focus: ComposerFocus?,
): Boolean {
    if (focus == null) return focused
    val saved = remember(state) { ComposerSelectionBookmark() }
    DisposableEffect(state, focus) {
        onDispose {
            if (focus.owner === state) {
                focus.owner = null
                focus.field = null
            }
        }
    }
    val source = state.text
    val range = state.selection
    SideEffect {
        focus.hasKeyboardFocus = focused
        if (focused) {
            focus.owner = state
            if (!saved.suspended) saved.update(source, range)
        }
    }
    LaunchedEffect(focused, state) {
        if (!focused && focus.owner === state) {
            // BasicTextField collapses the selection when a different control gets focus.
            saved.suspended = true
            saved.scroll = scroll.value
            saved.restore(state)
        } else if (focused && saved.suspended) {
            saved.suspended = false
            if (!pressing && saved.restore(state)) scroll.scrollTo(saved.scroll)
        }
    }
    return focused || focus.owner === state
}

private class ComposerSelectionBookmark {
    private var source: CharSequence = ""
    private var range = TextRange.Zero
    var scroll = 0
    var suspended = false

    fun update(text: CharSequence, selection: TextRange) {
        source = text
        range = selection
    }

    fun restore(state: TextFieldState): Boolean {
        if (source != state.text) return false
        if (state.selection == TextRange(range.max) && !range.collapsed) state.edit { selection = range }
        return state.selection == range
    }
}
