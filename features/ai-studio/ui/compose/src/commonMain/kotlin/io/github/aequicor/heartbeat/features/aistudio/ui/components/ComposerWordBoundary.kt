package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

/** A fence remains a separate stop even when its delimiter is hidden in the preview. */
internal fun String.composerFenceMarkerAt(index: Int): TextRange? {
    val marker = getOrNull(index)
    if (marker != '`' && marker != '~') return null
    var start = index
    var end = index + 1
    while (getOrNull(start - 1) == marker) start--
    while (getOrNull(end) == marker) end++
    val lineStart = lastIndexOf('\n', start - 1) + 1
    val lineEnd = indexOf('\n', end).let { if (it < 0) length else it }
    return TextRange(start, end).takeIf {
        end - start >= MinimumFenceLength && substring(lineStart, start).isBlank() &&
            (marker != '`' || indexOf('`', end) !in end until lineEnd)
    }
}

internal fun String.composerSourceStop(caret: Int, backward: Boolean, extend: Boolean, delete: Boolean): Int? {
    val adjacent = if (backward) caret - 1 else caret
    val fence = composerFenceMarkerAt(adjacent)
    val forwardSelection = extend && !delete && !backward
    val boundary = if (forwardSelection) skipHorizontalSpace(caret) else caret
    val lineBreak = if (backward) lineBreakLengthBefore(caret) else lineBreakLengthAt(boundary)
    val across = if (backward) boundary - lineBreak else boundary + lineBreak
    return when {
        fence != null -> if (backward) fence.start else fence.end
        getOrNull(adjacent) == QuoteCharacter -> if (backward) caret - 1 else caret + 1
        lineBreak > 0 -> breakStop(boundary, across, extend, forwardSelection)
        !extend -> null
        else -> punctuationOrIndent(adjacent, backward)
    }
}

private fun String.breakStop(boundary: Int, across: Int, extend: Boolean, forwardSelection: Boolean): Int? {
    val previousLine = lastIndexOf('\n', minOf(boundary, across) - 1) + 1
    val nextLine = maxOf(boundary, across)
    val bordersFence = composerFenceMarkerAt(skipHorizontalSpace(previousLine)) != null ||
        composerFenceMarkerAt(skipHorizontalSpace(nextLine)) != null
    if (bordersFence || extend && !forwardSelection) return across

    // Forward selection normally reaches the next word via the projected layout. Stop
    // before a fence or quote even when an intervening blank line hides that boundary.
    var first = nextLine
    while (first < length && this[first].isWhitespace()) first++
    return first.takeIf {
        forwardSelection && (composerFenceMarkerAt(first) != null || getOrNull(first) == QuoteCharacter)
    }
}

private fun String.skipHorizontalSpace(offset: Int): Int {
    var index = offset
    while (index < length && this[index].isWhitespace() && lineBreakLengthAt(index) == 0) index++
    return index
}

// If the rest of the physical line contains no word, keep punctuation and indentation
// separate. For example, deleting "    }" takes two steps and never consumes the previous LF.
private fun String.punctuationOrIndent(adjacent: Int, backward: Boolean): Int? {
    val step = if (backward) -1 else 1
    var index = adjacent
    var symbol: Int? = null
    while (index in indices && lineBreakLengthAt(index) == 0 && this[index] != QuoteCharacter) {
        if (this[index].isWordCharacter()) return null
        if (!this[index].isWhitespace()) symbol = index
        index += step
    }
    val last = symbol ?: (index - step)
    return if (backward) last else last + 1
}

internal fun String.composerWordEdge(caret: Int, backward: Boolean, layout: TextLayoutResult?): Int {
    val step = if (backward) -1 else 1
    var index = if (backward) caret - 1 else caret
    while (index in indices && !this[index].isWordCharacter()) index += step
    val word = if (index in indices) layout?.getWordBoundary(index) else null
    if (word != null && index in word) {
        // Some Unicode word-break implementations join tokens around a full stop.
        // A qualified identifier should instead be traversed one name at a time.
        while (index in word && this[index] != '.') index += step
    } else {
        // Key repeat can arrive before Compose has measured newly revealed syntax.
        while (index in indices && this[index].isWordCharacter()) index += step
    }
    return if (backward) index + 1 else index
}

private fun Char.isWordCharacter(): Boolean = when (category) {
    CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK,
    CharCategory.SURROGATE, CharCategory.OTHER_SYMBOL -> true
    else -> isLetterOrDigit() || this == '_'
}

private const val MinimumFenceLength = 3
