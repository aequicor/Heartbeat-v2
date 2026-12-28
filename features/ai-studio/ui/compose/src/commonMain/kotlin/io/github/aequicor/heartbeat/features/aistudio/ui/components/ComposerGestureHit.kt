package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

/** Source positions from the layout under the first press, before any Markdown appears. */
internal class ComposerGestureHit(
    val url: String?,
    val task: Int?,
    val word: TextRange?,
    val line: TextRange,
    val anchor: Int,
    val listMarker: Int?,
)

internal fun TextFieldState.composerHit(
    position: Offset,
    layout: TextLayoutResult,
    preview: ComposerDraftProjection,
    decorations: List<MarkdownDecoration>,
): ComposerGestureHit? {
    if (layout.layoutInput.text.text != preview.displayText(selection)) return null
    val glyph = layout.glyphAt(position)
    val source = text.toString()
    val index = preview.sourceOffset(glyph ?: layout.getOffsetForPosition(position), selection)
    val url = if (glyph == null) null else decorations.linkAt(index)
    val task = if (glyph != null && layout.layoutInput.text[glyph] in "☑☐") {
        index.takeIf { decorations.any { marker -> marker.listMarker && index in marker.construct } }
    } else null
    val word = glyph?.let {
        source.composerFenceMarkerAt(index) ?: source.fenceLanguageAt(index)
            ?: layout.sourceWord(glyph, preview, selection)
    }
    val start = decorations.listContentStart(source.lineAt(index))
    val end = source.indexOf('\n', index).let { if (it < 0) source.length else it }
    val textEnd = if (source.getOrNull(end - 1) == '\r') end - 1 else end
    val anchor = preview.sourceOffset(layout.getOffsetForPosition(position), selection)
    val marker = index.takeIf { glyph != null && decorations.hasMarkerAt(it) }
    return ComposerGestureHit(url, task, word, TextRange(start, textEnd.coerceAtLeast(start)), anchor, marker)
}

private fun TextLayoutResult.sourceWord(
    glyph: Int,
    preview: ComposerDraftProjection,
    selection: TextRange,
): TextRange? {
    val word = getWordBoundary(glyph)
    if (word.collapsed || glyph !in word) return null
    val start = preview.sourceOffset(word.min, selection)
    val end = preview.sourceOffset(word.max - 1, selection) + 1
    // Local prompt chips are atomic replacements; keep their native offset mapping.
    return TextRange(start, end).takeIf { preview.displayOffset(end, selection) == word.max }
}

internal fun List<MarkdownDecoration>.linkAt(index: Int): String? = firstOrNull {
    it.url != null && it.styleRange?.contains(index) == true
}?.url

private fun List<MarkdownDecoration>.hasMarkerAt(offset: Int) =
    any { it.listMarker && offset in (it.styleRange ?: it.construct) }
