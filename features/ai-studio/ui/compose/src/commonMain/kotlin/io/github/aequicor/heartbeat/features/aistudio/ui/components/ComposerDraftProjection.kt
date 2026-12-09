package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** A layout projection of one interval of the draft. The editor still owns the entire source. */
internal class ComposerDraftProjection(
    private val source: String,
    val window: TextRange,
    decorations: List<MarkdownDecoration>,
    composition: TextRange?,
    pressedSelection: () -> TextRange?,
) {

    private val text = source.substring(window.start, window.end)
    private val markdown = MarkdownOutputTransformation(
        if (window.length == source.length) decorations else decorations.inWindow(window),
        text,
        composition?.takeIf { it.min < window.end && it.max > window.start }?.relativeTo(window.start),
    ) { pressedSelection()?.relativeTo(window.start) }

    fun TextFieldBuffer.applyToBuffer() {
        // The snapshot used by BasicTextField and the window are both derived from the same state.
        // An IME query using older text must not apply the new window's offsets to that buffer.
        if (length != source.length || !asCharSequence().contentEquals(source)) return
        val originalSelection = selection
        if (window.end < length) replace(window.end, length, "")
        if (window.start > 0) replace(0, window.start, "")
        with(markdown) { applyMarkdown(originalSelection.relativeTo(window.start)) }
    }

    fun displayText(selection: TextRange): String = markdown.displayText(selection.relativeTo(window.start))

    fun displayLinks(selection: TextRange): List<TextRange> = markdown.displayLinks(selection.relativeTo(window.start))

    fun displayCodeSurfaces(selection: TextRange): List<ComposerCodeSurface> =
        markdown.displayCodeSurfaces(selection.relativeTo(window.start))

    fun displayCodeLines(selection: TextRange): List<ComposerCodeLine> =
        markdown.displayCodeLines(selection.relativeTo(window.start))

    fun displayOffset(sourceOffset: Int, selection: TextRange): Int = markdown.displayOffset(
        (sourceOffset - window.start).coerceIn(0, window.length), selection.relativeTo(window.start),
    )

    fun sourceOffset(displayOffset: Int, selection: TextRange): Int =
        window.start + markdown.sourceOffset(displayOffset, selection.relativeTo(window.start))

    fun linkStartingAt(offset: Int): IntRange? = markdown.linkStartingAt(offset - window.start)
        ?.let { (it.first + window.start)..(it.last + window.start) }

    fun linkEndingAt(offset: Int): IntRange? = markdown.linkEndingAt(offset - window.start)
        ?.let { (it.first + window.start)..(it.last + window.start) }
}

private fun TextRange.relativeTo(offset: Int): TextRange = TextRange(
    (start - offset).coerceAtLeast(0),
    (end - offset).coerceAtLeast(0),
)

private fun List<MarkdownDecoration>.inWindow(window: TextRange): List<MarkdownDecoration> = buildList {
    for (decoration in this@inWindow) {
        if (decoration.construct.first >= window.end) break
        decoration.inWindow(window)?.let(::add)
    }
}

private fun MarkdownDecoration.inWindow(window: TextRange): MarkdownDecoration? {
    val keepReplacement = construct.first >= window.start && construct.last < window.end
    val clippedStyle = styleRange?.clippedTo(window)
    val clippedSurface = codeSurface?.clippedTo(window)
    if (!keepReplacement && clippedStyle == null && clippedSurface == null) return null
    val visibleText = if (keepReplacement) text else ""
    val clippedHighlights = when {
        styleRange == null -> if (keepReplacement) highlights else listOf()
        clippedStyle == null -> listOf()
        else -> highlights.mapNotNull { highlight ->
            // Code token offsets include the inset before the source line. A window may start
            // or end inside that line, so trim the syntax ranges to the displayed fragment.
            val shift = styleRange.first - window.start - clippedStyle.first + visibleText.length - text.length
            val first = (highlight.start + shift).coerceAtLeast(0)
            val visibleLength = clippedStyle.last - clippedStyle.first + 1 + visibleText.length
            val end = (highlight.end + shift).coerceAtMost(visibleLength)
            if (first < end) highlight.copy(start = first, end = end) else null
        }
    }
    val clippedStart = (construct.first - window.start).coerceAtLeast(0)
    return copy(
        construct = if (keepReplacement) {
            clippedStart..construct.last - window.start
        } else clippedStart until clippedStart,
        text = visibleText,
        styleRange = clippedStyle,
        reveal = reveal.first - window.start..reveal.last - window.start,
        codeSurface = clippedSurface,
        highlights = clippedHighlights,
        link = keepReplacement && link,
        lineNumber = lineNumber.takeIf { construct.first >= window.start },
        label = label.takeIf { construct.first >= window.start },
    )
}

private fun IntRange.clippedTo(window: TextRange): IntRange? {
    val start = maxOf(first, window.start) - window.start
    val end = minOf(last, window.end - 1) - window.start
    return (start..end).takeUnless(IntRange::isEmpty)
}
