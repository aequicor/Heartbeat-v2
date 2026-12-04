package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

internal class ComposerEnterPress {

    private val pressed = mutableSetOf<Key>()

    fun isRepeat(event: KeyEvent): Boolean {
        if (!event.isComposerEnter) return false
        if (event.type == KeyEventType.KeyUp) pressed.remove(event.key)
        return event.type == KeyEventType.KeyDown && !pressed.add(event.key)
    }

    fun clear() = pressed.clear()
}

internal val KeyEvent.isComposerEnter: Boolean get() = key == Key.Enter || key == Key.NumPadEnter
