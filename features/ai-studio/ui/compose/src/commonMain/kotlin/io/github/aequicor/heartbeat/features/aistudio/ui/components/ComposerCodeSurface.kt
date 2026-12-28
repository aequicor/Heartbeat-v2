package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange

/** A previewed fence: its displayed range and the label painted in the header band. */
internal class ComposerCodeSurface(
    val range: TextRange,
    val label: String?,
    val bodyStart: Int,
    val hasHeader: Boolean,
    val hasClosing: Boolean,
    val editing: Boolean,
)
