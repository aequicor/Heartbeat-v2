package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

internal class MarkdownPaneLayout {

    var sourceFraction by mutableFloatStateOf(.5f)

    var columnWidth by mutableFloatStateOf(780f)

    val previewScroll = ScrollState(0)

    val sourceScroll = ScrollState(0)
}
