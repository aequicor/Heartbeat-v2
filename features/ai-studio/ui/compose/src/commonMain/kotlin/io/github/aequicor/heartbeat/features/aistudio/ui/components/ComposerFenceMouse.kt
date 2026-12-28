package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

// getOffsetForPosition returns the nearest caret stop. The right half of the
// last tick still belongs to the marker, even when the stop precedes the language.
internal fun TextLayoutResult.glyphAt(position: Offset): Int? {
    val stop = getOffsetForPosition(position)
    return when {
        stop > 0 && position in getBoundingBox(stop - 1) -> stop - 1
        stop < layoutInput.text.length && position in getBoundingBox(stop) -> stop
        else -> null
    }
}

internal fun String.fenceLanguageAt(index: Int): TextRange? {
    if (index !in indices || this[index].isWhitespace()) return null
    var first = index
    while (first > 0 && !this[first - 1].isWhitespace() && this[first - 1] !in "`~") first--
    var marker = first - 1
    while (marker >= 0 && (this[marker] == ' ' || this[marker] == '\t')) marker--
    return composerFenceMarkerAt(marker)?.let {
        var end = index + 1
        while (end < length && !this[end].isWhitespace()) end++
        TextRange(first, end)
    }
}
