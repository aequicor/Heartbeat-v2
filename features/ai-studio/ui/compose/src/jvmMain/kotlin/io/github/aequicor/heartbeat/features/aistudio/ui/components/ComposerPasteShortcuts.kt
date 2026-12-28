package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

private val macOs = System.getProperty("os.name").startsWith("Mac", ignoreCase = true)

internal actual fun KeyEvent.hasComposerParagraphModifier(): Boolean =
    !isMetaPressed && if (macOs) isAltPressed && !isCtrlPressed else isCtrlPressed && !isAltPressed

internal fun KeyEvent.isPasteShortcut(): Boolean = isPasteKey() && !isShiftPressed

internal fun KeyEvent.isPlainPasteShortcut(): Boolean = isPasteKey() && isShiftPressed

private fun KeyEvent.isPasteKey(): Boolean =
    type == KeyEventType.KeyDown && key == Key.V && !isAltPressed &&
        if (macOs) isMetaPressed && !isCtrlPressed else isCtrlPressed && !isMetaPressed
