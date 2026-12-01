package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue

@Composable
internal actual fun rememberRichPasteModifier(
    enabled: Boolean,
    currentField: () -> TextFieldValue,
    onPaste: (TextFieldValue) -> Unit,
): Modifier = Modifier
