package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed

internal actual fun KeyEvent.hasComposerParagraphModifier(): Boolean = isCtrlPressed && !isAltPressed && !isMetaPressed
